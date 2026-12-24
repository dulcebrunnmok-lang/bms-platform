"""Modbus TCP 从站模拟器（T20）。

- 支持 FC1/2/3/4/5/6/15/16，非法地址/数量返回 Modbus 异常响应；
- 内置电表模型：按功率累计电能（kWh，0.01 kWh 分辨率，32 位无符号跨两个寄存器）；
- 写入 ``reset_register`` 或调用 :meth:`ModbusSlave.reset_meters` 可模拟电表回零。
"""

from __future__ import annotations

import asyncio
import struct
from dataclasses import dataclass, field

from .config import ModbusConfig

ILLEGAL_FUNCTION = 0x01
ILLEGAL_DATA_ADDRESS = 0x02
ILLEGAL_DATA_VALUE = 0x03
SERVER_FAILURE = 0x04


def u16(value: int) -> bytes:
    return struct.pack(">H", value & 0xFFFF)


def u32(value: int) -> bytes:
    return struct.pack(">I", value & 0xFFFFFFFF)


class ModbusException(Exception):
    """Modbus 异常响应（携带异常码）。"""

    def __init__(self, code: int) -> None:
        super().__init__(f"modbus exception {code}")
        self.code = code


@dataclass
class Meter:
    """电表：功率恒定，电能随时间线性累计。"""

    name: str
    base_address: int
    power_kw: float
    kwh: float = 0.0

    def tick(self, seconds: float) -> None:
        if self.power_kw > 0:
            self.kwh += self.power_kw * seconds / 3600.0

    def reset(self) -> None:
        self.kwh = 0.0

    def register_value(self) -> int:
        """0.01 kWh 精度的 32 位无符号数。"""
        return int(round(self.kwh * 100)) & 0xFFFFFFFF


@dataclass
class RegisterBank:
    """寄存器与线圈地址空间（0 基）。"""

    size: int = 0
    holding: list[int] = field(default_factory=list)
    input_registers: list[int] = field(default_factory=list)
    coils: list[bool] = field(default_factory=list)
    discrete_inputs: list[bool] = field(default_factory=list)

    def __post_init__(self) -> None:
        if not self.holding:
            self.holding = [0] * self.size
        if not self.input_registers:
            self.input_registers = [0] * self.size
        if not self.coils:
            self.coils = [False] * self.size
        if not self.discrete_inputs:
            self.discrete_inputs = [False] * self.size


@dataclass
class ModbusSlave:
    """单个从站：纯 PDU 处理，便于单元测试与 TCP 服务复用。"""

    config: ModbusConfig
    bank: RegisterBank = field(default_factory=RegisterBank)
    meters: list[Meter] = field(default_factory=list)

    def __post_init__(self) -> None:
        if not self.meters:
            self.meters = [
                Meter(
                    name=str(meter["name"]),
                    base_address=int(meter["base_address"]),
                    power_kw=float(meter.get("power_kw", 0.0)),
                    kwh=float(meter.get("initial_kwh", 0.0)),
                )
                for meter in self.config.meters
            ]
        if self.bank.size < self.config.register_count:
            self.bank = RegisterBank(size=self.config.register_count)
        if self.bank.size <= self.config.reset_register:
            self.bank.size = self.config.reset_register + 1
            self.bank.holding.extend([0] * (self.bank.size - len(self.bank.holding)))
            self.bank.input_registers.extend([0] * (self.bank.size - len(self.bank.input_registers)))
            self.bank.coils.extend([False] * (self.bank.size - len(self.bank.coils)))
            self.bank.discrete_inputs.extend([False] * (self.bank.size - len(self.bank.discrete_inputs)))
        self.publish_meters()

    def tick(self, seconds: float) -> None:
        for meter in self.meters:
            meter.tick(seconds)
        self.publish_meters()

    def reset_meters(self) -> None:
        for meter in self.meters:
            meter.reset()
        self.publish_meters()

    def publish_meters(self) -> None:
        for meter in self.meters:
            value = meter.register_value()
            low = value & 0xFFFF
            high = (value >> 16) & 0xFFFF
            self._set_register(self.bank.holding, meter.base_address, low)
            self._set_register(self.bank.holding, meter.base_address + 1, high)

    def handle_pdu(self, pdu: bytes) -> bytes:
        if not pdu:
            raise ModbusException(ILLEGAL_FUNCTION)
        function = pdu[0]
        try:
            match function:
                case 1:
                    return self._read_bits(pdu, self.bank.coils, function)
                case 2:
                    return self._read_bits(pdu, self.bank.discrete_inputs, function)
                case 3:
                    return self._read_registers(pdu, self.bank.holding, function)
                case 4:
                    return self._read_registers(pdu, self.bank.input_registers, function)
                case 5:
                    return self._write_single_coil(pdu)
                case 6:
                    return self._write_single_register(pdu)
                case 15:
                    return self._write_multiple_coils(pdu)
                case 16:
                    return self._write_multiple_registers(pdu)
                case _:
                    raise ModbusException(ILLEGAL_FUNCTION)
        except ModbusException as exc:
            return bytes([function | 0x80, exc.code])

    def _read_bits(self, pdu: bytes, space: list[bool], function: int) -> bytes:
        if len(pdu) != 5:
            raise ModbusException(ILLEGAL_DATA_VALUE)
        address, quantity = struct.unpack(">HH", pdu[1:5])
        if quantity < 1 or quantity > 2000 or address + quantity > len(space):
            raise ModbusException(ILLEGAL_DATA_ADDRESS)
        payload = bytearray((quantity + 7) // 8)
        for index in range(quantity):
            if space[address + index]:
                payload[index // 8] |= 1 << (index % 8)
        return bytes([function, len(payload)]) + bytes(payload)

    def _read_registers(self, pdu: bytes, space: list[int], function: int) -> bytes:
        if len(pdu) != 5:
            raise ModbusException(ILLEGAL_DATA_VALUE)
        address, quantity = struct.unpack(">HH", pdu[1:5])
        if quantity < 1 or quantity > 125 or address + quantity > len(space):
            raise ModbusException(ILLEGAL_DATA_ADDRESS)
        payload = b"".join(u16(space[address + index]) for index in range(quantity))
        return bytes([function, len(payload)]) + payload

    def _write_single_coil(self, pdu: bytes) -> bytes:
        if len(pdu) != 5:
            raise ModbusException(ILLEGAL_DATA_VALUE)
        address, value = struct.unpack(">HH", pdu[1:5])
        if address >= len(self.bank.coils):
            raise ModbusException(ILLEGAL_DATA_ADDRESS)
        if value not in (0x0000, 0xFF00):
            raise ModbusException(ILLEGAL_DATA_VALUE)
        self.bank.coils[address] = value == 0xFF00
        return pdu

    def _write_single_register(self, pdu: bytes) -> bytes:
        if len(pdu) != 5:
            raise ModbusException(ILLEGAL_DATA_VALUE)
        address, value = struct.unpack(">HH", pdu[1:5])
        if address >= len(self.bank.holding):
            raise ModbusException(ILLEGAL_DATA_ADDRESS)
        if address == self.config.reset_register:
            self.reset_meters()
            return pdu
        self.bank.holding[address] = value
        return pdu

    def _write_multiple_coils(self, pdu: bytes) -> bytes:
        if len(pdu) < 6:
            raise ModbusException(ILLEGAL_DATA_VALUE)
        address, quantity = struct.unpack(">HH", pdu[1:5])
        byte_count = pdu[5]
        if quantity < 1 or quantity > 1968 or byte_count != (quantity + 7) // 8:
            raise ModbusException(ILLEGAL_DATA_VALUE)
        if address + quantity > len(self.bank.coils) or len(pdu) != 6 + byte_count:
            raise ModbusException(ILLEGAL_DATA_ADDRESS)
        for index in range(quantity):
            self.bank.coils[address + index] = bool(pdu[6 + index // 8] & (1 << (index % 8)))
        return pdu[:5]

    def _write_multiple_registers(self, pdu: bytes) -> bytes:
        if len(pdu) < 6:
            raise ModbusException(ILLEGAL_DATA_VALUE)
        address, quantity = struct.unpack(">HH", pdu[1:5])
        byte_count = pdu[5]
        if quantity < 1 or quantity > 123 or byte_count != quantity * 2:
            raise ModbusException(ILLEGAL_DATA_VALUE)
        if address + quantity > len(self.bank.holding) or len(pdu) != 6 + byte_count:
            raise ModbusException(ILLEGAL_DATA_ADDRESS)
        for index in range(quantity):
            self.bank.holding[address + index] = struct.unpack(
                ">H", pdu[6 + index * 2: 8 + index * 2]
            )[0]
        return pdu[:5]

    @staticmethod
    def _set_register(space: list[int], address: int, value: int) -> None:
        if 0 <= address < len(space):
            space[address] = value


class ModbusTcpServer:
    """Modbus TCP 监听器：MBAP 组帧 + 从站 PDU 处理。"""

    def __init__(self, slave: ModbusSlave) -> None:
        self.slave = slave
        self._server: asyncio.AbstractServer | None = None
        self._tick_task: asyncio.Task[None] | None = None

    @property
    def address(self) -> tuple[str, int]:
        if self._server is None or not self._server.sockets:
            return self.slave.config.bind_host, self.slave.config.bind_port
        host, port = self._server.sockets[0].getsockname()[:2]
        return str(host), int(port)

    async def start(self) -> None:
        self._server = await asyncio.start_server(
            self._handle_client, self.slave.config.bind_host, self.slave.config.bind_port
        )
        self._tick_task = asyncio.create_task(self._tick_loop())

    async def serve_forever(self) -> None:
        if self._server is None:
            await self.start()
        assert self._server is not None
        await self._server.serve_forever()

    async def close(self) -> None:
        if self._tick_task is not None:
            self._tick_task.cancel()
            self._tick_task = None
        if self._server is not None:
            self._server.close()
            await self._server.wait_closed()
            self._server = None

    async def _tick_loop(self) -> None:
        interval = max(0.05, self.slave.config.meter_interval_s)
        while True:
            await asyncio.sleep(interval)
            self.slave.tick(interval)

    async def _handle_client(self, reader: asyncio.StreamReader, writer: asyncio.StreamWriter) -> None:
        try:
            while True:
                header = await reader.readexactly(7)
                transaction_id, protocol_id, length, unit_id = struct.unpack(">HHHB", header)
                if protocol_id != 0 or length < 2:
                    return
                pdu = await reader.readexactly(length - 1)
                if unit_id not in (0, self.slave.config.unit_id):
                    # 未配置的从站地址：不响应，符合 Modbus 从站行为
                    continue
                response = self.slave.handle_pdu(pdu)
                writer.write(struct.pack(">HHHB", transaction_id, 0, len(response) + 1, unit_id) + response)
                await writer.drain()
        except (asyncio.IncompleteReadError, ConnectionError):
            return
        finally:
            writer.close()
            await writer.wait_closed()
