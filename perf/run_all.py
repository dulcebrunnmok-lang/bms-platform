#!/usr/bin/env python3
"""依次执行四类压测并汇总（T70）。

用法（仓库根目录）：
    python perf/run_all.py --config perf/perf.local.json --duration 60 --users 200 --rate 20000

结果写入 perf/results/<时间戳>/，并生成 summary.md。
"""

from __future__ import annotations

import argparse
import json
import subprocess
import sys
import time
from pathlib import Path

PERF_ROOT = Path(__file__).resolve().parent


def scenario_command(name: str, args: argparse.Namespace, json_out: Path) -> list[str]:
    command = [
        sys.executable,
        str(PERF_ROOT / "scenarios" / f"{name}.py"),
        "--config", args.config,
        "--duration", str(args.duration),
        "--warmup", str(args.warmup),
        "--json-out", str(json_out),
    ]
    if name == "ingest_write":
        command += ["--rate", str(args.rate)]
    elif name == "ws_push":
        command += ["--users", str(args.users), "--points", str(args.points), "--ingest-rate", str(args.rate)]
    elif name == "ts_query":
        command += ["--concurrency", str(args.query_concurrency)]
    elif name == "control":
        command += ["--concurrency", "4", "--requests", "20"]
    return command


def render_summary(results: dict[str, dict], out_dir: Path) -> Path:
    lines = [
        "# 压测汇总",
        "",
        f"- 生成时间：{time.strftime('%Y-%m-%d %H:%M:%S')}",
        f"- 结果目录：`{out_dir}`",
        "",
        "| 场景 | 样本数 | 错误 | P95 (ms) | P99 (ms) | 吞吐/秒 |",
        "|---|---:|---:|---:|---:|---:|",
    ]
    for name, payload in results.items():
        summary = payload.get("summary") or {}
        lines.append(
            f"| {name} | {summary.get('count', 0)} | {summary.get('errors', 0)} | "
            f"{summary.get('p95Ms')} | {summary.get('p99Ms')} | {summary.get('throughputPerSecond')} |"
        )
    lines += ["", "> 详细指标与目标值见同目录下各场景 JSON。", ""]
    path = out_dir / "summary.md"
    path.write_text("\n".join(lines), encoding="utf-8")
    return path


def main() -> int:
    parser = argparse.ArgumentParser(description="依次执行 T70 全部压测场景")
    parser.add_argument("--config", required=True, help="配置文件路径")
    parser.add_argument("--duration", type=float, default=60, help="每个场景测量时长（秒）")
    parser.add_argument("--warmup", type=float, default=10, help="每个场景预热时长（秒）")
    parser.add_argument("--users", type=int, default=200, help="WebSocket 并发连接数")
    parser.add_argument("--points", type=int, default=2000, help="每视图订阅点数")
    parser.add_argument("--rate", type=float, default=10000, help="接入写入速率（点/秒）")
    parser.add_argument("--query-concurrency", type=int, default=8, help="历史查询并发数")
    parser.add_argument("--only", nargs="*", help="只执行指定场景")
    args = parser.parse_args()
    args.config = str(Path(args.config).resolve())

    out_dir = PERF_ROOT / "results" / time.strftime("%Y%m%d-%H%M%S")
    out_dir.mkdir(parents=True, exist_ok=True)

    scenarios = ["ingest_write", "ws_push", "ts_query", "control"]
    if args.only:
        scenarios = [name for name in scenarios if name in set(args.only)]

    results: dict[str, dict] = {}
    failed = False
    for name in scenarios:
        json_out = out_dir / f"{name}.json"
        print(f"\n===== {name} =====")
        completed = subprocess.run(scenario_command(name, args, json_out), cwd=str(PERF_ROOT.parent))
        if json_out.exists():
            results[name] = json.loads(json_out.read_text(encoding="utf-8"))
        if completed.returncode != 0:
            failed = True
            print(f"[warn] 场景 {name} 退出码 {completed.returncode}")

    if results:
        summary_path = render_summary(results, out_dir)
        print(f"\n汇总已写入 {summary_path}")
        print(summary_path.read_text(encoding="utf-8"))
    return 1 if failed else 0


if __name__ == "__main__":
    raise SystemExit(main())
