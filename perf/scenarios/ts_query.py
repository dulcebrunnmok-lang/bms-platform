#!/usr/bin/env python3
"""历史查询压测（T70）。

并发调用 POST /ts/query，验证“单点 1 年曲线 < 1 秒”（architecture.md 1.2）。

用法（仓库根目录）：
    python perf/scenarios/ts_query.py --point-id 100001 --concurrency 8 --requests 40
    python perf/scenarios/ts_query.py --years 1 --concurrency 8 --duration 60
"""

from __future__ import annotations

import sys
import threading
import time
from concurrent.futures import ThreadPoolExecutor
from datetime import datetime, timedelta, timezone
from pathlib import Path
from typing import Any

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

import httpx  # noqa: E402

from perflib.auth import Session, fetch_point_ids, login  # noqa: E402
from perflib.cli import base_parser, emit, info  # noqa: E402
from perflib.config import api_url, load_config  # noqa: E402
from perflib.stats import Recorder, ScenarioResult  # noqa: E402


def iso_utc(value: datetime) -> str:
    return value.astimezone(timezone.utc).isoformat().replace("+00:00", "Z")


def build_request(args, config: dict, point_ids: list[str]) -> dict[str, Any]:
    query_config = config["tsQuery"]
    if args.point_id:
        selected = [args.point_id]
    elif query_config.get("pointIds"):
        selected = [str(item) for item in query_config["pointIds"]]
    else:
        selected = point_ids[:1]

    now = datetime.now(timezone.utc)
    from_value = args.from_value or query_config.get("from")
    to_value = args.to_value or query_config.get("to")
    if not from_value:
        from_value = iso_utc(now - timedelta(days=365 * args.years))
    if not to_value:
        to_value = iso_utc(now)
    return {
        "pointIds": selected,
        "from": from_value,
        "to": to_value,
        "resolution": args.resolution or query_config.get("resolution") or "AUTO",
        "agg": query_config.get("agg") or "AVG",
        "maxPoints": args.max_points or int(query_config.get("maxPoints") or 2000),
    }


def main() -> int:
    parser = base_parser("历史查询压测：POST /ts/query")
    parser.add_argument("--concurrency", type=int, default=8, help="并发请求数，默认 8")
    parser.add_argument("--requests", type=int, default=40, help="总请求数；0 表示按 --duration 持续压测")
    parser.add_argument("--point-id", help="只查询指定点位（默认取配置或第一个点位）")
    parser.add_argument("--years", type=float, default=1.0, help="未配置 from 时向前取多少年，默认 1")
    parser.add_argument("--from", dest="from_value", help="起始时间，ISO 8601（UTC）")
    parser.add_argument("--to", dest="to_value", help="结束时间，ISO 8601（UTC）")
    parser.add_argument("--resolution", help="AUTO / RAW / 1m / 15m / 1h / 1d")
    parser.add_argument("--max-points", type=int, help="单条曲线最大点数")
    parser.add_argument("--show-body", action="store_true", help="打印第一个响应体（排查用）")
    args = parser.parse_args()

    config = load_config(args.config)
    session: Session = login(config, config["accounts"][0])
    point_ids = fetch_point_ids(config, session, 50)
    if not point_ids and not args.point_id:
        print("[warn] 没有可用点位")
        return 2
    request_body = build_request(args, config, point_ids)
    info(f"查询 {len(request_body['pointIds'])} 个点位，{request_body['from']} ~ {request_body['to']}，"
         f"resolution={request_body['resolution']}，并发 {args.concurrency}")

    recorder = Recorder()
    lock = threading.Lock()
    remaining = [args.requests if args.requests > 0 else 0]
    stop_at = time.monotonic() + args.duration
    samples: list[str] = []
    seen_headers = {"resolution": "", "points": 0}

    def worker() -> None:
        nonlocal remaining
        with httpx.Client(timeout=30.0, headers=session.headers()) as client:
            while True:
                with lock:
                    if args.requests > 0:
                        if remaining[0] <= 0:
                            return
                        remaining[0] -= 1
                    elif time.monotonic() >= stop_at:
                        return
                started = time.perf_counter()
                error = False
                try:
                    response = client.post(api_url(config, "ts/query"), json=request_body)
                    if response.status_code != 200:
                        error = True
                        if len(samples) < 3:
                            samples.append(f"HTTP {response.status_code} {response.text[:200]}")
                    else:
                        payload = response.json()
                        series = payload.get("series") or []
                        seen_headers["resolution"] = str(payload.get("resolution"))
                        seen_headers["points"] = sum(len(item.get("data") or []) for item in series)
                        if args.show_body and len(samples) < 1:
                            samples.append(str(payload)[:500])
                except httpx.HTTPError as exc:
                    error = True
                    if len(samples) < 3:
                        samples.append(f"{type(exc).__name__}: {exc}")
                recorder.record((time.perf_counter() - started) * 1000, error=error)

    threads = min(max(args.concurrency, 1), 64)
    with ThreadPoolExecutor(max_workers=threads) as executor:
        futures = [executor.submit(worker) for _ in range(threads)]
        for future in futures:
            future.result()
    recorder.stop()

    summary = recorder.summary()
    result = ScenarioResult(
        scenario="ts_query",
        summary=summary,
        targets={"p95Ms": 1000.0},
        details={
            "request": {key: value for key, value in request_body.items() if key != "pointIds"},
            "pointCount": len(request_body["pointIds"]),
            "concurrency": threads,
            "resolutionUsed": seen_headers["resolution"],
            "returnedPoints": seen_headers["points"],
            "errors": samples,
        },
    )
    emit(result, args.json_out)
    return 0 if summary.errors == 0 else 1


if __name__ == "__main__":
    raise SystemExit(main())
