"""MQTT 上行数据发布器（T70 接入写入压测）。

按 docs/mqtt-protocol.md 第 3、4 节构造信封与批量点位数据，
以网关证书（mTLS）连接 EMQX，主题为 {projectCode}/{gatewayCode}/data。
"""

from __future__ import annotations

import json
import os
import ssl
import time
from typing import Any, Iterable

import paho.mqtt.client as mqtt

from perflib.config import resolve_path

CROCKFORD = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"


def ulid(ts_ms: int | None = None) -> str:
    """生成 26 位 Crockford Base32 ULID（满足 contracts/mqtt/envelope.schema.json）。"""
    milliseconds = int(time.time() * 1000) if ts_ms is None else ts_ms
    chars = ["0"] * 10
    for index in range(9, -1, -1):
        chars[index] = CROCKFORD[milliseconds & 31]
        milliseconds >>= 5
    randomness = "".join(CROCKFORD[byte % 32] for byte in os.urandom(16))[:16]
    return "".join(chars) + randomness


class DataPublisher:
    """一个网关身份的 MQTT 发布器。"""

    def __init__(self, config: dict[str, Any]) -> None:
        mqtt_config = config["mqtt"]
        self._config = mqtt_config
        self._batch_size = int(mqtt_config.get("batchSize") or 1000)
        self._qos = int(mqtt_config.get("qos") or 1)
        self._cfg_ver = int(mqtt_config.get("cfgVer") or 1)
        project_code = mqtt_config["projectCode"]
        gateway_code = mqtt_config["gatewayCode"]
        self._topic = f"{project_code}/{gateway_code}/data"
        self._client = self._build_client(mqtt_config, project_code, gateway_code)
        self.sent_points = 0
        self.sent_messages = 0
        self.failed = 0

    @staticmethod
    def _build_client(mqtt_config: dict[str, Any], project_code: str, gateway_code: str) -> mqtt.Client:
        client = mqtt.Client(
            mqtt.CallbackAPIVersion.VERSION2,
            client_id=f"perf-{os.getpid()}-{uuid_suffix()}",
            protocol=mqtt.MQTTv311,
        )
        if mqtt_config.get("tls", True):
            client.tls_set(
                ca_certs=str(resolve_path(mqtt_config["caFile"])),
                certfile=str(resolve_path(mqtt_config["certFile"])),
                keyfile=str(resolve_path(mqtt_config["keyFile"])),
                tls_version=ssl.PROTOCOL_TLS_CLIENT,
            )
        username = mqtt_config.get("username") or f"{project_code}/{gateway_code}"
        client.username_pw_set(username)
        client.reconnect_delay_set(min_delay=1, max_delay=30)
        return client

    def connect(self, timeout: float = 15.0) -> None:
        mqtt_config = self._config
        self._client.connect(mqtt_config["host"], int(mqtt_config["port"]), keepalive=30)
        self._client.loop_start()
        deadline = time.monotonic() + timeout
        while not self._client.is_connected():
            if time.monotonic() > deadline:
                self._client.loop_stop()
                raise TimeoutError(f"MQTT 连接超时：{mqtt_config['host']}:{mqtt_config['port']}")
            time.sleep(0.05)

    def publish_points(
        self,
        point_ids: Iterable[str],
        ts_ms: int,
        value_factory: Any = None,
        *,
        wait: bool = True,
        timeout: float = 10.0,
    ) -> int:
        """发布一轮点位数据；返回本轮点数。批次自动按 batchSize 切分。"""
        point_list = list(point_ids)
        total = 0
        for offset in range(0, len(point_list), self._batch_size):
            batch = point_list[offset:offset + self._batch_size]
            points = []
            for index, point_id in enumerate(batch):
                value = value_factory(offset + index) if value_factory else round(20 + (offset + index) % 50 * 0.1, 2)
                points.append([int(point_id), ts_ms, value, 0])
            payload = {
                "v": 1,
                "mid": ulid(ts_ms),
                "ts": ts_ms,
                "type": "data",
                "body": {"cfgVer": self._cfg_ver, "bf": False, "pts": points},
            }
            info = self._client.publish(
                self._topic,
                json.dumps(payload, separators=(",", ":"), ensure_ascii=False),
                qos=self._qos,
            )
            if info.rc != mqtt.MQTT_ERR_SUCCESS:
                self.failed += len(batch)
                continue
            if wait:
                info.wait_for_publish(timeout=timeout)
            self.sent_points += len(batch)
            self.sent_messages += 1
            total += len(batch)
        return total

    def close(self) -> None:
        try:
            self._client.disconnect()
        finally:
            self._client.loop_stop()


def uuid_suffix() -> str:
    return os.urandom(4).hex()
