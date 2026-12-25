#!/usr/bin/env python3
"""WebSocket 推送压测（T70）。

模拟 N 个并发用户建立 STOMP 连接，每个订阅一个视图（默认 2000 点），
同时以固定速率通过 MQTT 发布数据，测量“设备采样 → 页面收到推送”的端到端延迟。

用法（仓库根目录）：
    python perf/scenarios/ws_push.py --users 200 --points 2000 --with-ingest --ingest-rate 10000

约束（docs/api-design.md 5.2）：每个视图最多 2000 点、每个用户最多 5 个连接。
因此 200 个并发用户需要至少 40 个账号（每账号 5 连接）或 200 个账号。
"""

from __future__ import annotations

import asyncio
import json
import sys
import threading
import time
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

from perflib.auth import Session, fetch_point_ids, login_all  # noqa: E402
from perflib.cli import base_parser, emit, info, warn  # noqa: E402
from perflib.config import load_config  # noqa: E402
from perflib.ingest import DataPublisher  # noqa: E402
from perflib.stats import Recorder, ScenarioResult  # noqa: E402
from perflib.stomp import StompConnection  # noqa: E402

MAX_CONNECTIONS_PER_USER = 5
MAX_POINTS_PER_VIEW = 2000


class IngestThread:
    """后台 MQTT 发布线程：按目标速率循环发布全部订阅点位。"""

    def __init__(self, config: dict, point_ids: list[str], rate: float) -> None:
        self._publisher = DataPublisher(config)
        self._point_ids = point_ids
        self._rate = max(rate, 1.0)
        self._stop = threading.Event()
        self._thread = threading.Thread(target=self._run, name="perf-ingest", daemon=True)
        self._error: Exception | None = None

    def start(self) -> None:
        self._publisher.connect()
        self._thread.start()

    def _run(self) -> None:
        batch = max(1, min(len(self._point_ids), 1000))
        interval = batch / self._rate
        try:
            while not self._stop.is_set():
                started = time.monotonic()
                self._publisher.publish_points(self._point_ids[:batch], int(time.time() * 1000))
                sleep_for = interval - (time.monotonic() - started)
                if sleep_for > 0:
                    self._stop.wait(sleep_for)
                else:
                    self._stop.wait(0)
        except Exception as exc:  # noqa: BLE001 - 线程内异常转交主流程
            self._error = exc
            self._stop.set()

    def stop(self) -> None:
        self._stop.set()
        self._thread.join(timeout=10)
        self._publisher.close()

    @property
    def error(self) -> Exception | None:
        return self._error


async def run(args, config: dict, sessions: list[Session], point_ids: list[str]) -> ScenarioResult:
    users = args.users
    maximum = len(sessions) * MAX_CONNECTIONS_PER_USER
    if users > maximum:
        raise SystemExit(
            f"{users} 个并发连接需要至少 {(users + MAX_CONNECTIONS_PER_USER - 1) // MAX_CONNECTIONS_PER_USER} "
            f"个账号（每账号最多 {MAX_CONNECTIONS_PER_USER} 连接），当前只有 {len(sessions)} 个"
        )
    if args.points > MAX_POINTS_PER_VIEW:
        raise SystemExit(f"每个视图最多 {MAX_POINTS_PER_VIEW} 个点位")

    recorder = Recorder()
    state: dict[str, int | None] = {"measure_start_ms": None}
    accepted = 0
    ignored = 0
    failed_connections = 0
    frames = 0
    items = 0
    stop = asyncio.Event()
    ready = asyncio.Event()
    ready_lock = asyncio.Lock()
    ready_count = 0

    ingest = None
    if args.with_ingest:
        ingest = IngestThread(config, point_ids, args.ingest_rate)

    async def client_loop(index: int) -> None:
        nonlocal accepted, ignored, failed_connections, frames, items, ready_count
        session = sessions[index % len(sessions)]
        view_id = f"perf-{index}"
        connection = StompConnection(
            config["wsUrl"], session.token, session.project_id,
            max_size=max(16 * 1024 * 1024, args.points * 128),
        )
        try:
            await connection.connect()
            await connection.subscribe("/user/queue/rt", f"sub-{index}")
            await connection.send_json("/app/rt.subscribe", {
                "viewId": view_id,
                "pointIds": point_ids[:args.points],
            })
        except Exception as exc:  # noqa: BLE001 - 单个连接失败不影响整体
            failed_connections += 1
            warn(f"连接 {index} 建立失败：{exc}")
            await connection.close()
            return
        else:
            async with ready_lock:
                ready_count += 1
                if ready_count >= users:
                    ready.set()

        try:
            while not stop.is_set():
                try:
                    frame = await connection.recv(timeout=5)
                except TimeoutError:
                    continue
                except Exception as exc:  # noqa: BLE001
                    warn(f"连接 {index} 接收失败：{exc}")
                    break
                if frame.command != "MESSAGE":
                    continue
                try:
                    payload = json.loads(frame.body) if frame.body else {}
                except json.JSONDecodeError:
                    continue
                kind = payload.get("t")
                if kind == "rt.ack":
                    accepted += int(payload.get("accepted") or 0)
                    ignored += len(payload.get("ignored") or [])
                elif kind == "rt":
                    measure_start = state["measure_start_ms"]
                    if measure_start is None:
                        continue
                    now_ms = time.time() * 1000
                    for item in payload.get("items") or []:
                        if len(item) < 2:
                            continue
                        ts = int(item[1])
                        latency = now_ms - ts
                        # 只统计测量期内新产生的数据，丢弃订阅快照与异常时钟值
                        if ts >= measure_start - 500 and 0 <= latency < 600_000:
                            recorder.record(latency)
                            items += 1
                    frames += 1
        finally:
            await connection.close()

    tasks = [asyncio.create_task(client_loop(index)) for index in range(users)]
    try:
        try:
            await asyncio.wait_for(ready.wait(), timeout=args.connect_timeout)
        except asyncio.TimeoutError:
            warn(f"{args.connect_timeout}s 内只有 {ready_count}/{users} 个连接就绪，继续执行")
        if ready_count == 0:
            raise SystemExit("没有任何 WebSocket 连接建立成功")

        info(f"{ready_count} 个连接就绪，订阅点位 accepted={accepted} ignored={ignored}，"
             f"开始预热 {args.warmup}s")
        if ingest is not None:
            ingest.start()
            info(f"后台 MQTT 发布已启动，目标 {args.ingest_rate} 点/秒")

        await asyncio.sleep(args.warmup)
        info(f"预热结束，开始测量 {args.duration}s")
        if ingest is not None and ingest.error:
            warn(f"MQTT 发布线程异常：{ingest.error}")
        measured_start = time.time() * 1000
        state["measure_start_ms"] = int(measured_start)
        await asyncio.sleep(args.duration)
        stop_at = time.time() * 1000
        info(f"测量结束：{frames} 帧 / {items} 个值，耗时 {(stop_at - measured_start) / 1000:.1f}s")
    finally:
        stop.set()
        for task in tasks:
            task.cancel()
        await asyncio.gather(*tasks, return_exceptions=True)
        if ingest is not None:
            ingest.stop()

    recorder.stop()
    summary = recorder.summary()
    result = ScenarioResult(
        scenario="ws_push",
        summary=summary,
        targets={"p95Ms": 2000, "users": users, "pointsPerView": args.points},
        details={
            "users": users,
            "readyConnections": ready_count,
            "failedConnections": failed_connections,
            "pointsPerView": args.points,
            "acceptedPoints": accepted,
            "ignoredPoints": ignored,
            "pushFrames": frames,
            "pushItems": items,
            "withIngest": bool(ingest),
            "ingestRate": args.ingest_rate if ingest else 0,
            "note": "延迟 = 收到推送时刻 - 数据采样时间戳；已丢弃订阅快照与超过 10 分钟的异常值",
        },
    )
    return result


def main() -> int:
    parser = base_parser("WebSocket 推送压测：STOMP 订阅 + 可选的 MQTT 写入")
    parser.add_argument("--users", type=int, default=200, help="并发 WebSocket 连接数，默认 200")
    parser.add_argument("--points", type=int, default=2000, help="每个视图订阅点位数，最大 2000")
    parser.add_argument("--with-ingest", dest="with_ingest", action="store_true", default=True,
                        help="同时启动 MQTT 写入以测端到端延迟（默认开启）")
    parser.add_argument("--no-ingest", dest="with_ingest", action="store_false", help="只测推送，不写入")
    parser.add_argument("--ingest-rate", type=float, default=10000, help="写入速率（点/秒），默认 10000")
    parser.add_argument("--connect-timeout", type=float, default=60, help="等待全部连接就绪的超时（秒）")
    args = parser.parse_args()

    config = load_config(args.config)
    sessions = login_all(config)
    point_ids = fetch_point_ids(config, sessions[0], args.points)
    if len(point_ids) < args.points:
        warn(f"可用点位只有 {len(point_ids)} 个，订阅点数按实际数量")
        args.points = len(point_ids)
    if not point_ids:
        warn("没有可用点位")
        return 2

    info(f"账号 {len(sessions)} 个，连接 {args.users} 个，每视图 {args.points} 点")
    result = asyncio.run(run(args, config, sessions, point_ids))
    emit(result, args.json_out)
    p95 = result.summary.p95_ms
    if p95 is None:
        warn("没有收到任何推送数据，请检查接入链路与点位是否存在")
        return 1
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
