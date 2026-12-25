#!/usr/bin/env python3
"""接入写入压测（T70）。

以网关身份通过 mTLS 连接 EMQX，向 {project}/{gateway}/data 按目标速率发布
批量点位数据，验证接入服务写入吞吐。

用法（仓库根目录）：
    python perf/scenarios/ingest_write.py --rate 20000 --duration 60

注意：需要先准备可登录账号与真实点位（脚本会自动从 /points 拉取）。
"""

from __future__ import annotations

import sys
import time
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

from perflib.auth import fetch_point_ids, login  # noqa: E402
from perflib.cli import base_parser, emit, info, warn  # noqa: E402
from perflib.config import load_config  # noqa: E402
from perflib.ingest import DataPublisher  # noqa: E402
from perflib.stats import Recorder, ScenarioResult  # noqa: E402


def main() -> int:
    parser = base_parser("接入写入压测：MQTT 批量上行数据")
    parser.add_argument("--rate", type=float, default=10000, help="目标写入速率（点/秒），默认 10000")
    parser.add_argument("--batch-size", type=int, default=1000, help="每条消息点位数，最大 1000")
    parser.add_argument("--point-count", type=int, default=2000, help="参与压测的点位数，默认 2000")
    args = parser.parse_args()

    config = load_config(args.config)
    batch_size = max(1, min(args.batch_size, 1000))
    config["mqtt"]["batchSize"] = batch_size

    session = login(config, config["accounts"][0])
    point_ids = fetch_point_ids(config, session, args.point_count)
    if not point_ids:
        warn("没有可用点位，无法压测")
        return 2

    publisher = DataPublisher(config)
    publisher.connect()
    info(f"已连接 {config['mqtt']['host']}:{config['mqtt']['port']}，"
         f"主题 {config['mqtt']['projectCode']}/{config['mqtt']['gatewayCode']}/data，"
         f"点位 {len(point_ids)}，批次 {batch_size}")

    recorder = Recorder()
    interval = batch_size / args.rate if args.rate > 0 else 0.0
    started = time.monotonic()
    measured_start = started + args.warmup
    next_tick = time.monotonic()
    rounds = 0
    last_report = time.monotonic()
    measured_points = 0

    try:
        while True:
            now = time.monotonic()
            if now >= measured_start + args.duration:
                break
            round_started = time.monotonic()
            offset = (rounds * batch_size) % len(point_ids)
            batch = [point_ids[(offset + index) % len(point_ids)] for index in range(batch_size)]
            publisher.publish_points(batch, int(time.time() * 1000))
            rounds += 1
            if now >= measured_start:
                measured_points += min(batch_size, len(point_ids))
                recorder.record((time.monotonic() - round_started) * 1000)
            if time.monotonic() - last_report >= 5:
                elapsed = max(time.monotonic() - measured_start, 1e-9)
                info(f"已写入 {measured_points} 点，实测 {measured_points / elapsed:.0f} 点/秒")
                last_report = time.monotonic()
            next_tick += interval
            sleep_for = next_tick - time.monotonic()
            if sleep_for > 0:
                time.sleep(sleep_for)
            else:
                next_tick = time.monotonic()
    finally:
        publisher.close()

    recorder.stop()
    elapsed = max(time.monotonic() - measured_start, 1e-9)
    summary = recorder.summary()
    actual_rate = measured_points / elapsed
    info(f"完成：{measured_points} 点 / {rounds} 条消息，实测 {actual_rate:.0f} 点/秒，"
         f"失败 {publisher.failed} 点")
    if publisher.failed:
        warn(f"MQTT 发布失败 {publisher.failed} 点，请检查 EMQX 与 ACL")

    result = ScenarioResult(
        scenario="ingest_write",
        summary=summary,
        targets={"pointsPerSecond": args.rate},
        details={
            "targetRate": args.rate,
            "actualPointsPerSecond": round(actual_rate, 1),
            "points": measured_points,
            "messages": publisher.sent_messages,
            "batchSize": batch_size,
            "pointCount": len(point_ids),
            "failedPoints": publisher.failed,
            "note": "summary 为单条 MQTT 消息发布耗时（含 QoS1 PUBACK），端到端延迟见 ws_push",
        },
    )
    emit(result, args.json_out)
    return 0 if publisher.failed == 0 else 1


if __name__ == "__main__":
    raise SystemExit(main())
