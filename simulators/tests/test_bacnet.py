"""BACnet/IP 模拟器服务测试（T20）。"""

from __future__ import annotations

import asyncio
import struct

import pytest

from bms_simulators.bacnet.objects import ObjectDatabase, ObjectType, PropertyId
from bms_simulators.bacnet.server import BacnetDeviceServer
from bms_simulators.bacnet.tags import (
    Reader,
    closing_tag,
    encode_null,
    encode_real,
    opening_tag,
)
from bms_simulators.config import DeviceConfig


def context_object_id(tag: int, object_type: int, instance: int) -> bytes:
    value = ((object_type & 0x3FF) << 22) | (instance & 0x3FFFFF)
    return bytes([(tag << 4) | 0x08 | 4]) + struct.pack(">I", value)


def context_unsigned(tag: int, value: int) -> bytes:
    payload = value.to_bytes(max(1, (value.bit_length() + 7) // 8), "big")
    return bytes([(tag << 4) | 0x08 | len(payload)]) + payload


def make_server(object_count: int = 30) -> BacnetDeviceServer:
    config = DeviceConfig(device_instance=1001, name="Simulator", object_count=object_count,
                          pattern="sine", interval_s=1.0, bind_host="127.0.0.1", bind_port=0)
    return BacnetDeviceServer(config, ObjectDatabase(device_instance=1001, device_name="Simulator",
                                                     object_count=object_count, pattern="sine"))


def read_request(invoke: int, object_type: int, instance: int, prop: int,
                 array_index: int | None = None) -> bytes:
    payload = context_object_id(0, object_type, instance) + context_unsigned(1, prop)
    if array_index is not None:
        payload += context_unsigned(2, array_index)
    return bytes([0x00, 0x05, invoke, 12]) + payload


def write_request(invoke: int, object_type: int, instance: int, value: bytes,
                  priority: int | None = None) -> bytes:
    payload = context_object_id(0, object_type, instance) + context_unsigned(1, int(PropertyId.PRESENT_VALUE))
    payload += opening_tag(3) + value + closing_tag(3)
    if priority is not None:
        payload += context_unsigned(4, priority)
    return bytes([0x00, 0x05, invoke, 15]) + payload


def read_ack_value(response: bytes) -> object:
    assert response[0] >> 4 == 2, response
    reader = Reader(response[4:])
    reader.read_context_object_id(0)
    property_id = reader.read_context_unsigned(1)
    assert property_id == int(PropertyId.PRESENT_VALUE)
    reader.expect_opening(3)
    value = reader.read_application_value()
    reader.expect_closing(3)
    return value


def test_who_is_returns_i_am() -> None:
    server = make_server()
    response = server.handle_apdu(bytes([0x10, 8]))
    assert response is not None
    assert response[1] == 0
    reader = Reader(response[2:])
    assert reader.read_application_value() == (int(ObjectType.DEVICE), 1001)


def test_who_is_with_range_outside_does_not_reply() -> None:
    server = make_server()
    who_is = bytes([0x10, 8]) + context_unsigned(0, 2000) + context_unsigned(1, 3000)
    assert server.handle_apdu(who_is) is None


def test_read_property_returns_present_value() -> None:
    server = make_server()
    response = server.handle_apdu(read_request(1, int(ObjectType.ANALOG_INPUT), 1,
                                               int(PropertyId.PRESENT_VALUE)))
    assert response is not None
    assert read_ack_value(response) == pytest.approx(22.0, abs=4.0)


def test_read_property_with_array_index() -> None:
    server = make_server(120)
    database = server.database
    analog_value = next(obj for obj in database.objects.values()
                        if obj.object_type == ObjectType.ANALOG_VALUE)
    analog_value.write(21.5, 8)
    response = read_request(2, int(ObjectType.ANALOG_VALUE), analog_value.instance,
                            int(PropertyId.PRIORITY_ARRAY), 8)
    ack = server.handle_apdu(response)
    assert ack is not None
    reader = Reader(ack[4:])
    reader.read_context_object_id(0)
    assert reader.read_context_unsigned(1) == int(PropertyId.PRIORITY_ARRAY)
    assert reader.read_context_unsigned(2) == 8
    reader.expect_opening(3)
    assert reader.read_application_value() == pytest.approx(21.5)
    reader.expect_closing(3)


def test_write_with_priority_and_relinquish() -> None:
    server = make_server(120)
    analog_value = next(obj for obj in server.database.objects.values()
                        if obj.object_type == ObjectType.ANALOG_VALUE)
    ack = server.handle_apdu(write_request(3, int(ObjectType.ANALOG_VALUE), analog_value.instance,
                                           encode_real(21.5), priority=8))
    assert ack == bytes([0x20, 0x00, 3, 15])
    assert analog_value.present_value() == pytest.approx(21.5)

    server.handle_apdu(write_request(4, int(ObjectType.ANALOG_VALUE), analog_value.instance,
                                     encode_null(), priority=8))
    assert analog_value.present_value() == pytest.approx(analog_value.simulated_value)


def test_write_read_only_object_returns_error() -> None:
    server = make_server()
    response = server.handle_apdu(write_request(5, int(ObjectType.ANALOG_INPUT), 1,
                                                encode_real(1.0), priority=8))
    assert response is not None
    assert response[0] >> 4 == 5
    reader = Reader(response[4:])
    assert reader.read_application_value() == 2  # PROPERTY
    assert reader.read_application_value() == 40  # WRITE_ACCESS_DENIED


def test_read_property_multiple() -> None:
    server = make_server()
    request = (
        bytes([0x00, 0x05, 6, 14])
        + context_object_id(0, int(ObjectType.ANALOG_INPUT), 1)
        + opening_tag(1)
        + context_unsigned(0, int(PropertyId.PRESENT_VALUE))
        + context_unsigned(0, int(PropertyId.OBJECT_NAME))
        + closing_tag(1)
    )
    response = server.handle_apdu(request)
    assert response is not None
    reader = Reader(response[4:])
    reader.read_context_object_id(0)
    reader.expect_opening(1)
    properties = []
    for _ in range(2):
        prop_id = reader.read_context_unsigned(2)
        reader.expect_opening(4)
        value = reader.read_application_value()
        reader.expect_closing(4)
        properties.append((prop_id, value))
    reader.expect_closing(1)
    assert properties[0][0] == int(PropertyId.PRESENT_VALUE)
    assert properties[1][0] == int(PropertyId.OBJECT_NAME)
    assert properties[1][1].startswith("AI-")


def test_unknown_object_returns_error() -> None:
    server = make_server()
    response = server.handle_apdu(read_request(7, int(ObjectType.ANALOG_INPUT), 9999,
                                               int(PropertyId.PRESENT_VALUE)))
    assert response is not None
    assert response[0] >> 4 == 5


def test_datagram_wrapping() -> None:
    server = make_server()
    apdu = bytes([0x10, 8])
    npdu = b"\x01\x00" + apdu
    datagram = b"\x81\x0a" + len(npdu).to_bytes(2, "big") + npdu
    response = server.handle_datagram(datagram)
    assert response is not None
    assert response[:2] == b"\x81\x0a"
    assert response[4:6] == b"\x01\x00"
    assert response[7] == 0  # I-Am


def test_udp_server_answers_who_is() -> None:
    async def scenario() -> None:
        server = make_server(object_count=5)
        await server.start()
        assert server._transport is not None
        host, port = server._transport.get_extra_info("sockname")[:2]
        loop = asyncio.get_running_loop()
        received: asyncio.Future[bytes] = loop.create_future()

        class Client(asyncio.DatagramProtocol):
            def datagram_received(self, data: bytes, addr: tuple[str, int]) -> None:
                if not received.done():
                    received.set_result(data)

        transport, _ = await loop.create_datagram_endpoint(Client, local_addr=("127.0.0.1", 0))
        npdu = b"\x01\x00" + bytes([0x10, 8])
        datagram = b"\x81\x0a" + len(npdu).to_bytes(2, "big") + npdu
        transport.sendto(datagram, (host, port))
        response = await asyncio.wait_for(received, timeout=3)
        assert response[7] == 0
        transport.close()
        await server.close()

    asyncio.run(scenario())
