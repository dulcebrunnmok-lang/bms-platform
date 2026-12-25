"""登录与点位清单获取（T70）。"""

from __future__ import annotations

from dataclasses import dataclass
from typing import Any

import httpx

from perflib.config import ConfigError, api_url, configured_point_ids, project_id_of


@dataclass(frozen=True)
class Session:
    """一个压测账号的登录态。"""

    username: str
    token: str
    project_id: str

    def headers(self) -> dict[str, str]:
        return {
            "Authorization": f"Bearer {self.token}",
            "X-Project-Id": self.project_id,
        }


def login(config: dict[str, Any], account: dict[str, Any], timeout: float = 10.0) -> Session:
    url = api_url(config, "auth/login")
    with httpx.Client(timeout=timeout) as client:
        response = client.post(url, json={
            "username": account["username"],
            "password": account["password"],
        })
    if response.status_code != 200:
        raise ConfigError(
            f"账号 {account['username']} 登录失败：HTTP {response.status_code} {response.text[:200]}"
        )
    token = response.json().get("accessToken")
    if not token:
        raise ConfigError(f"账号 {account['username']} 登录响应缺少 accessToken")
    return Session(account["username"], token, project_id_of(config, account))


def login_all(config: dict[str, Any]) -> list[Session]:
    sessions = [login(config, account) for account in config["accounts"]]
    return sessions


def fetch_point_ids(
    config: dict[str, Any],
    session: Session,
    limit: int,
    timeout: float = 15.0,
) -> list[str]:
    """从 /points 分页拉取真实点位 ID，保证压测数据能通过点位归属校验。

    拉取失败或数量不足时回退到配置文件中的 ids / 连续区间。
    """
    points_config = config["points"]
    if not points_config.get("fetch", True):
        return configured_point_ids(config, limit)

    collected: list[str] = []
    page = 1
    try:
        with httpx.Client(timeout=timeout, headers=session.headers()) as client:
            while len(collected) < limit:
                response = client.get(api_url(config, "points"), params={"page": page, "size": 200})
                if response.status_code != 200:
                    raise ConfigError(f"GET /points 返回 HTTP {response.status_code}")
                payload = response.json()
                items = payload.get("items") or []
                for item in items:
                    point_id = item.get("id")
                    if point_id is not None:
                        collected.append(str(point_id))
                        if len(collected) >= limit:
                            break
                if len(items) < 200:
                    break
                page += 1
    except (httpx.HTTPError, ValueError, ConfigError) as exc:
        print(f"[warn] 拉取点位清单失败（{exc}），回退到配置中的点位范围")

    if not collected:
        return configured_point_ids(config, limit)
    if len(collected) < limit:
        print(f"[warn] 只拉到 {len(collected)} 个点位，少于目标 {limit}")
    return collected
