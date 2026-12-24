"""BACnet/IP 设备模拟器服务端（T20）：BVLC / NPDU / APDU 与读写服务。"""

from __future__ import annotations

import asyncio
import logging
from dataclasses import dataclass

from ..config import DeviceConfig
from .objects import (
    ERROR_CLASS_PROPERTY,
    ERROR_CLASS_SERVICES,
    ERROR_INVALID_ARRAY_INDEX,
    ERROR_UNKNOWN_PROPERTY,
    BacnetError,
    ObjectDatabase,
    ObjectType,
    read_property,
    write_property,
)
from .tags import (
    Reader,
    encode_constructed,
    encode_context_object_id,
    encode_enumerated,
    encode_object_id,
    encode_unsigned,
)

LOGGER = logging.getLogger(__name__)

BVLC_TYPE = 0x81
BVLC_ORIGINAL_UNICAST = 0x0A
BVLC_ORIGINAL_BROADCAST = 0x0B
BVLC_FORWARDED_NPDU = 0x04

SERVICE_I_AM = 0
SERVICE_READ_PROPERTY = 12
SERVICE_READ_PROPERTY_MULTIPLE = 14
SERVICE_WRITE_PROPERTY = 15
SERVICE_WHO_IS = 8

ERROR_CODE_SERVICE_REQUEST_DENIED = 8


@dataclass
class _ReadAccess:
    object_type: int
    instance: int
    prop: int
    array_index: int | None


def _npdu_apdu(npdu: bytes) -> bytes | None:
    if len(npdu) < 2 or npdu[0] != 0x01:
        return None
    control = npdu[1]
    pos = 2
    if control & 0x20:  # 目的地址（DNET/DLEN/DADR）
        if len(npdu) < pos + 3:
            return None
        pos += 2
        dlen = npdu[pos]
        pos += 1 + dlen
    if control & 0x80:  # 网络层报文，不处理
        return None
    return npdu[pos:]


def _wrap_npdu(apdu: bytes) -> bytes:
    return bytes([0x01, 0x00]) + apdu


def _complex_ack(invoke_id: int, service: int, payload: bytes) -> bytes:
    return bytes([0x20, 0x00, invoke_id, service]) + payload


def _error_pdu(invoke_id: int, service: int, error: BacnetError) -> bytes:
    return bytes([0x50, 0x00, invoke_id, service]) + encode_enumerated(error.error_class) + \
        encode_enumerated(error.error_code)


def _i_am(device_instance: int) -> bytes:
    payload = (
        encode_object_id(ObjectType.DEVICE, device_instance)
        + encode_unsigned(480)
        + encode_enumerated(3)
        + encode_unsigned(999)
    )
    return bytes([0x10, SERVICE_I_AM]) + payload


class BacnetDeviceServer:
    """单设备 BACnet/IP 模拟器；``handle_datagram`` 为纯函数，便于单元测试。"""

    def __init__(self, config: DeviceConfig, database: ObjectDatabase | None = None) -> None:
        self.config = config
        self.database = database or ObjectDatabase(
            device_instance=config.device_instance,
            device_name=config.name,
            object_count=config.object_count,
            pattern=config.pattern,
        )
        self._transport: asyncio.DatagramTransport | None = None
        self._protocol: asyncio.DatagramProtocol | None = None
        self._tick_task: asyncio.Task[None] | None = None

    async def start(self) -> None:
        loop = asyncio.get_running_loop()
        server = self

        class _Protocol(asyncio.DatagramProtocol):
            def connection_made(self, transport: asyncio.BaseTransport) -> None:
                assert isinstance(transport, asyncio.DatagramTransport)
                server._transport = transport

            def datagram_received(self, data: bytes, addr: tuple[str, int]) -> None:
                response = server.handle_datagram(data)
                if response is not None and server._transport is not None:
                    server._transport.sendto(response, addr)

        transport, protocol = await loop.create_datagram_endpoint(
            _Protocol, local_addr=(self.config.bind_host, self.config.bind_port)
        )
        self._transport = transport  # type: ignore[assignment]
        self._protocol = protocol
        self._tick_task = asyncio.create_task(self._tick_loop())

    async def serve_forever(self) -> None:
        if self._transport is None:
            await self.start()
        while True:
            await asyncio.sleep(3600)

    async def close(self) -> None:
        if self._tick_task is not None:
            self._tick_task.cancel()
            self._tick_task = None
        if self._transport is not None:
            self._transport.close()
            self._transport = None

    async def _tick_loop(self) -> None:
        interval = max(0.05, self.config.interval_s)
        while True:
            await asyncio.sleep(interval)
            self.database.tick(interval)

    def handle_datagram(self, data: bytes) -> bytes | None:
        if len(data) < 4 or data[0] != BVLC_TYPE:
            return None
        function = data[1]
        if function in (BVLC_ORIGINAL_UNICAST, BVLC_ORIGINAL_BROADCAST):
            npdu = data[4:]
            bvlc = bytes([BVLC_TYPE, BVLC_ORIGINAL_UNICAST]) + b"\x00\x00"
        elif function == BVLC_FORWARDED_NPDU:
            npdu = data[10:]
            bvlc = bytes([BVLC_TYPE, BVLC_ORIGINAL_UNICAST]) + b"\x00\x00"
        else:
            return None
        apdu = _npdu_apdu(npdu)
        if apdu is None:
            return None
        response = self.handle_apdu(apdu)
        if response is None:
            return None
        body = _wrap_npdu(response)
        return bvlc[:2] + len(body).to_bytes(2, "big") + body

    def handle_apdu(self, apdu: bytes) -> bytes | None:
        if not apdu:
            return None
        pdu_type = apdu[0] >> 4
        if pdu_type == 1:  # Unconfirmed-Request
            service = apdu[1] if len(apdu) > 1 else -1
            if service == SERVICE_WHO_IS:
                if self._who_is_matches(apdu[2:]):
                    return _i_am(self.config.device_instance)
            return None
        if pdu_type != 0 or len(apdu) < 4:  # 只处理 Confirmed-Request
            return None
        flags = apdu[0] & 0x0F
        if flags & 0x08:  # 分段请求不支持
            return None
        invoke_id = apdu[2]
        service = apdu[3]
        data = apdu[4:]
        try:
            payload = self._handle_confirmed(service, data)
        except BacnetError as error:
            return _error_pdu(invoke_id, service, error)
        return _complex_ack(invoke_id, service, payload)

    def _handle_confirmed(self, service: int, data: bytes) -> bytes:
        reader = Reader(data)
        if service == SERVICE_READ_PROPERTY:
            object_id = reader.read_context_object_id(0)
            prop = reader.read_context_unsigned(1)
            array_index = reader.read_context_unsigned(2) if not reader.eof() else None
            return self._read_property_response(object_id, prop, array_index)
        if service == SERVICE_READ_PROPERTY_MULTIPLE:
            return self._read_property_multiple(reader)
        if service == SERVICE_WRITE_PROPERTY:
            return self._write_property(reader)
        raise BacnetError(ERROR_CLASS_SERVICES, ERROR_CODE_SERVICE_REQUEST_DENIED)

    def _who_is_matches(self, data: bytes) -> bool:
        if not data:
            return True
        reader = Reader(data)
        low = 0
        high = 0x3FFFFF
        while not reader.eof():
            header = reader.read_tag()
            if header.context and header.number == 0:
                low = int.from_bytes(reader.read_payload(header), "big")
            elif header.context and header.number == 1:
                high = int.from_bytes(reader.read_payload(header), "big")
            else:
                return True
        return low <= self.config.device_instance <= high

    def _read_property_response(self, object_id: tuple[int, int], prop: int,
                                array_index: int | None) -> bytes:
        value = read_property(self.database, object_id[0], object_id[1], prop, array_index)
        payload = encode_context_object_id(0, object_id[0], object_id[1]) + encode_unsigned(prop, True, 1)
        if array_index is not None:
            payload += encode_unsigned(array_index, True, 2)
        return payload + encode_constructed(3, value)

    def _read_property_multiple(self, reader: Reader) -> bytes:
        object_id = reader.read_context_object_id(0)
        reader.expect_opening(1)
        requests: list[tuple[int, int | None]] = []
        while True:
            header = reader.read_tag()
            if header.context and header.kind == "closing" and header.number == 1:
                break
            if not (header.context and header.number == 0 and header.kind == "primitive"):
                raise BacnetError(ERROR_CLASS_PROPERTY, ERROR_UNKNOWN_PROPERTY)
            prop = int.from_bytes(reader.read_payload(header), "big")
            array_index = None
            position = reader.mark()
            next_header = reader.read_tag()
            if next_header.context and next_header.number == 1 and next_header.kind == "primitive":
                array_index = int.from_bytes(reader.read_payload(next_header), "big")
            else:
                reader.reset(position)
            requests.append((prop, array_index))
        results = bytearray()
        for prop, array_index in requests:
            value = read_property(self.database, object_id[0], object_id[1], prop, array_index)
            element = encode_unsigned(prop, True, 2)
            if array_index is not None:
                element += encode_unsigned(array_index, True, 3)
            results.extend(element + encode_constructed(4, value))
        return encode_context_object_id(0, object_id[0], object_id[1]) + encode_constructed(1, bytes(results))

    def _write_property(self, reader: Reader) -> bytes:
        object_id = reader.read_context_object_id(0)
        prop = reader.read_context_unsigned(1)
        header = reader.read_tag()
        if header.context and header.number == 2 and header.kind == "primitive":
            reader.read_payload(header)
            raise BacnetError(ERROR_CLASS_PROPERTY, ERROR_INVALID_ARRAY_INDEX)
        if not (header.context and header.number == 3 and header.kind == "opening"):
            raise BacnetError(ERROR_CLASS_PROPERTY, ERROR_UNKNOWN_PROPERTY)
        value = reader.read_application_value()
        reader.expect_closing(3)
        priority = None
        if not reader.eof():
            priority = reader.read_context_unsigned(4)
        write_property(self.database, object_id[0], object_id[1], prop, value, priority)
        return b""

    def object_count(self) -> int:
        return len(self.database.objects)

    def get_object(self, object_type: int, instance: int):
        return self.database.get(object_type, instance)
