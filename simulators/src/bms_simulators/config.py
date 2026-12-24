"""模拟器配置（T20）：按配置文件一次生成任意规模的点位（默认 5 万点）。"""

from __future__ import annotations

import json
from dataclasses import asdict, dataclass, field
from pathlib import Path
from typing import Any


@dataclass(slots=True)
class DeviceConfig:
    """一台 BACnet/IP 模拟设备。"""

    device_instance: int = 1001
    name: str = "Simulator AHU"
    object_count: int = 20
    pattern: str = "sine"  # sine | random | counter
    interval_s: float = 1.0
    bind_host: str = "0.0.0.0"
    bind_port: int = 47808


@dataclass(slots=True)
class ModbusConfig:
    """一个 Modbus TCP 从站。"""

    name: str = "Simulator Meter"
    unit_id: int = 1
    bind_host: str = "0.0.0.0"
    bind_port: int = 15020
    register_count: int = 1000
    meter_interval_s: float = 1.0
    # 写入该保持寄存器（值 1）即模拟所有电表回零
    reset_register: int = 60000
    # 电表：有功功率（kW），累计电能寄存器起始地址（2 个保持寄存器，32 位无符号，0.01 kWh）
    meters: list[dict[str, Any]] = field(default_factory=lambda: [
        {"name": "kWh-1", "base_address": 0, "power_kw": 12.5, "initial_kwh": 0.0}
    ])


@dataclass(slots=True)
class SimulatorConfig:
    """模拟器总配置。"""

    bacnet: list[DeviceConfig] = field(default_factory=list)
    modbus: list[ModbusConfig] = field(default_factory=list)

    def to_json(self) -> str:
        return json.dumps(self.to_dict(), indent=2, ensure_ascii=False)

    def to_dict(self) -> dict[str, Any]:
        return {
            "bacnet": [asdict(device) for device in self.bacnet],
            "modbus": [asdict(modbus) for modbus in self.modbus],
        }

    @classmethod
    def from_dict(cls, payload: dict[str, Any]) -> SimulatorConfig:
        return cls(
            bacnet=[DeviceConfig(**device) for device in payload.get("bacnet", [])],
            modbus=[ModbusConfig(**modbus) for modbus in payload.get("modbus", [])],
        )

    @classmethod
    def load(cls, path: str | Path) -> SimulatorConfig:
        return cls.from_dict(json.loads(Path(path).read_text(encoding="utf-8")))

    def save(self, path: str | Path) -> None:
        Path(path).write_text(self.to_json(), encoding="utf-8")


def generate_config(total_points: int = 50_000, devices: int = 50) -> SimulatorConfig:
    """按总点数均分到若干 BACnet 设备，并生成对应的 Modbus 电表寄存器。

    ``total_points=50000, devices=50`` 即每台设备 1000 个对象。同时生成一台
    Modbus 从站，寄存器数量覆盖 5 万点轮询所需的地址空间。
    """
    if total_points <= 0:
        raise ValueError("total_points 必须大于 0")
    if devices <= 0:
        raise ValueError("devices 必须大于 0")
    per_device = max(1, total_points // devices)
    remainder = total_points - per_device * devices
    bacnet = [
        DeviceConfig(
            device_instance=1000 + index + 1,
            name=f"Simulator-{index + 1}",
            object_count=per_device + (1 if index < remainder else 0),
            pattern=("sine", "random", "counter")[index % 3],
        )
        for index in range(devices)
    ]
    modbus = [
        ModbusConfig(
            name="Simulator-Meter",
            register_count=total_points * 2,
            meters=[{"name": f"kWh-{index + 1}", "base_address": index * 2,
                     "power_kw": 10.0 + index, "initial_kwh": 0.0}
                    for index in range(min(devices, 100))],
        )
    ]
    return SimulatorConfig(bacnet=bacnet, modbus=modbus)
