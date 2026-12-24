"""Modbus TCP 从站模拟器测试（T20）。"""

from __future__ import annotations

import asyncio
import struct

from bms_simulators.config import ModbusConfig
from bms_simulators.modbus import ModbusSlave, ModbusTcpServer


def make_slave(**overrides: object) -> ModbusSlave:
    defaults: dict[str, object] = {
        "name": "meter",
        "unit_id": 1,
        "register_count": 100,
        "reset_register": 90,
        "meter_interval_s": 1.0,
        "bind_host": "127.0.0.1",
        "bind_port": 0,
        "meters": [{"name": "kWh-1", "base_address": 0, "power_kw": 10.0, "initial_kwh": 0.0}],
    }
    defaults.update(overrides)
    return ModbusSlave(ModbusConfig(**defaults))  # type: ignore[arg-type]


def test_meter_register_layout() -> None:
    slave = make_slave()
    slave.meters[0].kwh = 1.23
    slave.publish_meters()
    response = slave.handle_pdu(bytes([3, 0, 0, 0, 2]))
    assert response[:2] == bytes([3, 4])
    low, high = struct.unpack(">HH", response[2:])
    assert low == 123
    assert high == 0


def test_tick_accumulates_energy() -> None:
    slave = make_slave()
    slave.tick(3600)
    assert slave.meters[0].kwh == 10.0
    assert struct.unpack(">H", slave.handle_pdu(bytes([3, 0, 0, 0, 1]))[2:4])[0] == 1000


def test_reset_register_returns_meter_to_zero() -> None:
    slave = make_slave()
    slave.tick(7200)
    assert slave.meters[0].kwh == 20.0
    response = slave.handle_pdu(bytes([6, 0, 90, 0, 1]))
    assert response == bytes([6, 0, 90, 0, 1])
    assert slave.meters[0].kwh == 0.0


def test_write_and_read_multiple_registers() -> None:
    slave = make_slave()
    write = bytes([16, 0, 10, 0, 2, 4, 0x12, 0x34, 0x56, 0x78])
    assert slave.handle_pdu(write) == bytes([16, 0, 10, 0, 2])
    read = slave.handle_pdu(bytes([3, 0, 10, 0, 2]))
    assert read == bytes([3, 4, 0x12, 0x34, 0x56, 0x78])


def test_register_beyond_address_space_returns_exception() -> None:
    slave = make_slave()
    response = slave.handle_pdu(bytes([3, 0, 99, 0, 5]))
    assert response == bytes([0x83, 0x02])


def test_unknown_function_returns_exception() -> None:
    slave = make_slave()
    assert slave.handle_pdu(bytes([7])) == bytes([0x87, 0x01])


def test_coils_roundtrip() -> None:
    slave = make_slave()
    assert slave.handle_pdu(bytes([5, 0, 3, 0xFF, 0x00])) == bytes([5, 0, 3, 0xFF, 0x00])
    response = slave.handle_pdu(bytes([1, 0, 3, 0, 1]))
    assert response == bytes([1, 1, 0x01])


def test_tcp_server_reads_holding_register() -> None:
    async def scenario() -> None:
        slave = make_slave()
        slave.bank.holding[5] = 4321
        server = ModbusTcpServer(slave)
        await server.start()
        host, port = server.address
        reader, writer = await asyncio.open_connection("127.0.0.1", port)
        request = struct.pack(">HHHB", 7, 0, 6, 1) + bytes([3, 0, 5, 0, 1])
        writer.write(request)
        await writer.drain()
        header = await reader.readexactly(7)
        transaction_id, protocol_id, length, unit_id = struct.unpack(">HHHB", header)
        pdu = await reader.readexactly(length - 1)
        assert (transaction_id, protocol_id, unit_id) == (7, 0, 1)
        assert pdu == bytes([3, 2]) + struct.pack(">H", 4321)
        writer.close()
        await writer.wait_closed()
        await server.close()

    asyncio.run(scenario())
