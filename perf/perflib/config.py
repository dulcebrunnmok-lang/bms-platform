"""压测配置加载（T70）。

配置文件为 JSON；所有相对路径以仓库根目录为基准（例如 deploy/certs/ca.crt）。
默认读取 perf/perf.local.json（本地实际配置，不提交），不存在时回退到
perf/perf.example.json（占位值，仅用于查看字段）。
"""

from __future__ import annotations

import json
import os
from pathlib import Path
from typing import Any

REPO_ROOT = Path(__file__).resolve().parents[2]

DEFAULT_CONFIG_PATH = REPO_ROOT / "perf" / "perf.local.json"
EXAMPLE_CONFIG_PATH = REPO_ROOT / "perf" / "perf.example.json"

DEFAULTS: dict[str, Any] = {
    "baseUrl": "http://localhost:8080",
    "apiPrefix": "/api/v1",
    "wsUrl": "ws://localhost:8080/ws",
    "projectId": "1",
    "accounts": [],
    "mqtt": {
        "host": "localhost",
        "port": 8883,
        "tls": True,
        "caFile": "deploy/certs/ca.crt",
        "certFile": "deploy/certs/gw-demo-gw01.crt",
        "keyFile": "deploy/certs/gw-demo-gw01.key",
        "projectCode": "demo",
        "gatewayCode": "gw01",
        "username": "",
        "qos": 1,
        "batchSize": 1000,
        "cfgVer": 1,
    },
    "points": {
        "ids": [],
        "fetch": True,
        "startId": 100001,
        "count": 2000,
    },
    "tsQuery": {
        "pointIds": [],
        "from": "",
        "to": "",
        "resolution": "AUTO",
        "agg": "AVG",
        "maxPoints": 2000,
    },
    "control": {
        "pointId": "",
        "value": 1,
        "source": "UI",
    },
}


class ConfigError(RuntimeError):
    """配置缺失或非法。"""


def _merge(defaults: dict[str, Any], override: dict[str, Any]) -> dict[str, Any]:
    merged = dict(defaults)
    for key, value in override.items():
        if isinstance(value, dict) and isinstance(merged.get(key), dict):
            merged[key] = _merge(merged[key], value)
        else:
            merged[key] = value
    return merged


def load_config(path: str | os.PathLike[str] | None = None) -> dict[str, Any]:
    """读取并补齐默认配置。path 为空时按环境变量 → 本地配置 → 示例配置查找。"""
    if path:
        config_path = Path(path)
    elif os.environ.get("BMS_PERF_CONFIG"):
        config_path = Path(os.environ["BMS_PERF_CONFIG"])
    elif DEFAULT_CONFIG_PATH.exists():
        config_path = DEFAULT_CONFIG_PATH
    else:
        config_path = EXAMPLE_CONFIG_PATH

    if not config_path.is_absolute():
        config_path = (Path.cwd() / config_path).resolve()
    if not config_path.exists():
        raise ConfigError(f"配置文件不存在：{config_path}")

    raw = json.loads(config_path.read_text(encoding="utf-8"))
    config = _merge(DEFAULTS, raw)
    config["_path"] = str(config_path)

    accounts = config.get("accounts") or []
    if not accounts:
        raise ConfigError("accounts 不能为空：请在配置文件中提供至少一个可登录账号")
    for index, account in enumerate(accounts, start=1):
        if not account.get("username") or not account.get("password"):
            raise ConfigError(f"accounts[{index}] 缺少 username 或 password")
        account.setdefault("projectId", config["projectId"])

    return config


def resolve_path(value: str) -> Path:
    """把配置中的相对路径解析为仓库根下的绝对路径。"""
    path = Path(value)
    if not path.is_absolute():
        path = REPO_ROOT / path
    return path


def api_url(config: dict[str, Any], path: str) -> str:
    base = config["baseUrl"].rstrip("/")
    prefix = config["apiPrefix"].strip("/")
    return f"{base}/{prefix}/{path.lstrip('/')}"


def project_id_of(config: dict[str, Any], account: dict[str, Any]) -> str:
    return str(account.get("projectId") or config["projectId"])


def configured_point_ids(config: dict[str, Any], limit: int) -> list[str]:
    """按配置生成点位列表；ids 为空时退化为 startId 起的连续区间。"""
    points = config["points"]
    ids = [str(item) for item in (points.get("ids") or [])]
    if ids:
        return ids[:limit]
    start = int(points.get("startId") or 100001)
    count = min(int(points.get("count") or 0), limit)
    if count <= 0:
        raise ConfigError("points.ids 为空时必须提供 points.count")
    return [str(start + offset) for offset in range(count)]
