"""最小 STOMP 1.2 over WebSocket 客户端（T70）。

只实现压测需要的帧：CONNECT / CONNECTED / SUBSCRIBE / SEND / MESSAGE / ERROR / RECEIPT。
不使用 SockJS；端点与订阅语义见 docs/api-design.md 第 5 节。
"""

from __future__ import annotations

import asyncio
import json
from dataclasses import dataclass, field
from typing import Any
from urllib.parse import urlparse

import websockets

NULL = "\x00"


class StompError(RuntimeError):
    """服务端返回 ERROR 帧或协议解析失败。"""


@dataclass
class StompFrame:
    command: str
    headers: dict[str, str] = field(default_factory=dict)
    body: str = ""

    def json(self) -> Any:
        return json.loads(self.body) if self.body else None


def encode_frame(command: str, headers: dict[str, str] | None = None, body: str = "") -> str:
    lines = [command]
    for key, value in (headers or {}).items():
        lines.append(f"{key}:{value}")
    return "\n".join(lines) + "\n\n" + body + NULL


def parse_frames(buffer: str) -> tuple[list[StompFrame], str]:
    """从缓冲区解析全部完整帧，返回 (帧列表, 剩余缓冲区)。"""
    frames: list[StompFrame] = []
    while True:
        end = buffer.find(NULL)
        if end < 0:
            return frames, buffer
        raw = buffer[:end].replace("\r\n", "\n")
        buffer = buffer[end + 1:]
        raw = raw.lstrip("\n")
        if not raw:
            continue
        head, _, body = raw.partition("\n\n")
        lines = head.split("\n")
        command = lines[0].strip()
        headers: dict[str, str] = {}
        for line in lines[1:]:
            key, separator, value = line.partition(":")
            if separator:
                headers[key.strip()] = value.strip()
        frames.append(StompFrame(command, headers, body))


class StompConnection:
    """一个 STOMP 连接；心跳交由 WebSocket ping 维持（heart-beat:0,0）。"""

    def __init__(self, url: str, token: str, project_id: str, *, max_size: int = 16 * 1024 * 1024):
        self._url = url
        self._token = token
        self._project_id = project_id
        self._max_size = max_size
        self._ws: Any = None
        self._buffer = ""
        self._pending: list[StompFrame] = []
        self._connected = asyncio.Event()

    async def connect(self) -> None:
        host = urlparse(self._url).netloc or "localhost"
        self._ws = await websockets.connect(
            self._url,
            max_size=self._max_size,
            ping_interval=20,
            ping_timeout=20,
            close_timeout=5,
        )
        await self._ws.send(encode_frame("CONNECT", {
            "accept-version": "1.2",
            "host": host,
            "heart-beat": "0,0",
            "Authorization": f"Bearer {self._token}",
            "X-Project-Id": self._project_id,
        }))
        frame = await self._recv_frame(timeout=10)
        if frame.command != "CONNECTED":
            raise StompError(f"CONNECT 未成功：{frame.command} {frame.body[:200]}")
        self._connected.set()

    async def subscribe(self, destination: str, subscription_id: str = "sub-0") -> None:
        await self._ws.send(encode_frame("SUBSCRIBE", {
            "id": subscription_id,
            "destination": destination,
            "ack": "auto",
        }))

    async def send_json(self, destination: str, payload: dict[str, Any]) -> None:
        await self._ws.send(encode_frame("SEND", {
            "destination": destination,
            "content-type": "application/json",
        }, json.dumps(payload, ensure_ascii=False)))

    async def recv(self, timeout: float = 30.0) -> StompFrame:
        return await self._recv_frame(timeout)

    async def _recv_frame(self, timeout: float) -> StompFrame:
        while True:
            if not self._pending:
                frames, self._buffer = parse_frames(self._buffer)
                self._pending.extend(frames)
            if self._pending:
                frame = self._pending.pop(0)
                if frame.command == "ERROR":
                    raise StompError(frame.headers.get("message") or frame.body[:200])
                return frame
            try:
                message = await asyncio.wait_for(self._ws.recv(), timeout=timeout)
            except asyncio.TimeoutError as exc:
                raise TimeoutError(f"等待 STOMP 帧超时（{timeout}s）") from exc
            if isinstance(message, bytes):
                message = message.decode("utf-8")
            self._buffer += message

    async def close(self) -> None:
        if self._ws is not None:
            try:
                await self._ws.send(encode_frame("DISCONNECT"))
            except Exception:  # noqa: BLE001 - 关闭阶段忽略发送失败
                pass
            await self._ws.close()
            self._ws = None
