#!/usr/bin/env python3
"""控制链路压测（T70）。

默认只调用 POST /control/commands:prepare（预校验，不下发指令），用于测量
校验流水线延迟与拒绝率。只有显式传入 --execute 才会真正下发并轮询到终态，
测量“下发 → 回读确认”延迟（control-safety.md，验收 P95 < 3 秒）。

用法（仓库根目录）：
    # 只做预校验，安全，不改变现场设备
    python perf/scenarios/control.py --concurrency 4 --requests 20

    # 真实下发（需要可控点位与在线网关；会对设备写值）
    python perf/scenarios/control.py --execute --point-id 100001 --value 1 --requests 5
"""

from __future__ import annotations

import sys
import threading
import time
import uuid
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
from typing import Any

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

import httpx  # noqa: E402

from perflib.auth import login  # noqa: E402
from perflib.cli import base_parser, emit, info, warn  # noqa: E402
from perflib.config import api_url, load_config  # noqa: E402
from perflib.stats import Recorder, ScenarioResult  # noqa: E402

TERMINAL_STATUSES = {"REJECTED", "SUCCESS", "FAILED", "TIMEOUT"}


def poll_command(client: httpx.Client, config: dict, command_id: str, timeout_s: float) -> tuple[str, float]:
    started = time.perf_counter()
    status = "UNKNOWN"
    while time.perf_counter() - started < timeout_s:
        response = client.get(api_url(config, f"control/commands/{command_id}"))
        if response.status_code == 200:
            status = str(response.json().get("status") or "UNKNOWN")
            if status in TERMINAL_STATUSES:
                break
        time.sleep(0.2)
    return status, (time.perf_counter() - started) * 1000


def main() -> int:
    parser = base_parser("控制链路压测：prepare 预校验 / execute 下发与回读")
    parser.add_argument("--concurrency", type=int, default=4, help="并发数，默认 4")
    parser.add_argument("--requests", type=int, default=20, help="总请求数，默认 20")
    parser.add_argument("--interval", type=float, default=0.2, help="每个并发任务的最小请求间隔（秒）")
    parser.add_argument("--execute", action="store_true", help="真正下发控制指令（默认只预校验）")
    parser.add_argument("--point-id", help="被测点位（默认取配置 control.pointId 或第一个点位）")
    parser.add_argument("--value", help="目标值（默认取配置 control.value）")
    parser.add_argument("--reason", default="性能压测", help="指令原因（L3 点位必填）")
    parser.add_argument("--poll-timeout", type=float, default=35, help="等待终态的最长时间（秒）")
    args = parser.parse_args()

    config = load_config(args.config)
    session = login(config, config["accounts"][0])
    control_config = config["control"]
    point_id = args.point_id or control_config.get("pointId")
    if not point_id:
        # 优先选择可写点位，避免预校验必然失败
        with httpx.Client(timeout=15.0, headers=session.headers()) as client:
            response = client.get(api_url(config, "points"), params={"writable": True, "size": 1})
            items = response.json().get("items") or [] if response.status_code == 200 else []
        point_id = str(items[0]["id"]) if items else None
    if not point_id:
        warn("没有可写点位，请通过 --point-id 指定")
        return 2
    value: Any = args.value if args.value is not None else control_config.get("value", 1)
    if isinstance(value, str) and value.isdigit():
        value = int(value)

    if args.execute:
        warn(f"真实下发模式：将对点位 {point_id} 写入 {value}，请确认该点位可控且网关在线")
    else:
        info("只做预校验（不会改变设备状态）；真实下发请加 --execute")

    recorder = Recorder()
    terminal_recorder = Recorder()
    lock = threading.Lock()
    remaining = [args.requests]
    status_counts: dict[str, int] = {}
    errors: list[str] = []

    def worker() -> None:
        with httpx.Client(timeout=30.0, headers=session.headers()) as client:
            while True:
                with lock:
                    if remaining[0] <= 0:
                        return
                    remaining[0] -= 1
                request_body = {
                    "pointId": point_id,
                    "value": value,
                    "action": "WRITE",
                    "source": control_config.get("source") or "UI",
                }
                started = time.perf_counter()
                try:
                    prepared = client.post(api_url(config, "control/commands:prepare"), json=request_body)
                except httpx.HTTPError as exc:
                    recorder.record((time.perf_counter() - started) * 1000, error=True)
                    with lock:
                        errors.append(f"{type(exc).__name__}: {exc}")
                    continue
                recorder.record((time.perf_counter() - started) * 1000, error=prepared.status_code != 200)
                if prepared.status_code != 200:
                    with lock:
                        errors.append(f"prepare HTTP {prepared.status_code} {prepared.text[:200]}")
                    continue
                payload = prepared.json()
                with lock:
                    key = "allowed" if payload.get("allowed") else "rejected"
                    status_counts[key] = status_counts.get(key, 0) + 1
                if not args.execute or not payload.get("allowed"):
                    time.sleep(args.interval)
                    continue

                command_body = dict(request_body)
                command_body["confirmToken"] = payload.get("confirmToken")
                command_body["reason"] = args.reason
                command_started = time.perf_counter()
                created = client.post(
                    api_url(config, "control/commands"),
                    json=command_body,
                    headers={"Idempotency-Key": f"perf-{uuid.uuid4().hex}"},
                )
                if created.status_code not in (200, 201):
                    terminal_recorder.record((time.perf_counter() - command_started) * 1000, error=True)
                    with lock:
                        errors.append(f"execute HTTP {created.status_code} {created.text[:200]}")
                    continue
                command_id = str(created.json().get("id"))
                status, elapsed_ms = poll_command(client, config, command_id, args.poll_timeout)
                terminal_recorder.record(elapsed_ms, error=status not in {"SUCCESS"})
                with lock:
                    status_counts[status] = status_counts.get(status, 0) + 1
                time.sleep(args.interval)

    threads = min(max(args.concurrency, 1), 16)
    with ThreadPoolExecutor(max_workers=threads) as executor:
        futures = [executor.submit(worker) for _ in range(threads)]
        for future in futures:
            future.result()
    recorder.stop()
    terminal_recorder.stop()

    summary = recorder.summary()
    result = ScenarioResult(
        scenario="control_execute" if args.execute else "control_prepare",
        summary=summary,
        targets={"p95Ms": 3000.0} if args.execute else {},
        details={
            "execute": args.execute,
            "pointId": point_id,
            "value": value,
            "concurrency": threads,
            "requests": args.requests,
            "statusCounts": status_counts,
            "terminalLatency": terminal_recorder.summary().to_dict() if args.execute else None,
            "errors": errors[:5],
            "note": "summary 为预校验延迟；terminalLatency 为下发到终态的延迟（含回读）" if args.execute
                    else "默认只预校验，不下发指令",
        },
    )
    emit(result, args.json_out)
    if args.execute and terminal_recorder.summary().count == 0:
        warn("没有指令到达终态，请检查网关回执")
        return 1
    return 0 if summary.errors == 0 else 1


if __name__ == "__main__":
    raise SystemExit(main())
