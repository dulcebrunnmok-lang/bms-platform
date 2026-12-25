"""场景脚本公共 CLI 与结果输出（T70）。"""

from __future__ import annotations

import argparse
import json
from pathlib import Path
from typing import Any

from perflib.stats import ScenarioResult


def base_parser(description: str) -> argparse.ArgumentParser:
    parser = argparse.ArgumentParser(description=description)
    parser.add_argument("--config", help="配置文件路径，默认 perf/perf.local.json 或 perf.example.json")
    parser.add_argument("--json-out", help="把结果写入指定 JSON 文件")
    parser.add_argument("--duration", type=float, default=60.0, help="测量时长（秒），默认 60")
    parser.add_argument("--warmup", type=float, default=10.0, help="预热时长（秒），默认 10，不计入统计")
    return parser


def emit(result: ScenarioResult, json_out: str | None) -> None:
    payload = result.to_dict()
    print(json.dumps(payload, ensure_ascii=False, indent=2))
    if json_out:
        path = Path(json_out)
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(json.dumps(payload, ensure_ascii=False, indent=2), encoding="utf-8")
        print(f"结果已写入 {path}")


def warn(message: str) -> None:
    print(f"[warn] {message}")


def info(message: str) -> None:
    print(f"[perf] {message}")
