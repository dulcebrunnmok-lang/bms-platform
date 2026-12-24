"""BACnet 对象模型（T20）：模拟对象、优先级数组与属性编码。"""

from __future__ import annotations

import math
import random
from dataclasses import dataclass, field
from enum import IntEnum

from .tags import (
    closing_tag,
    encode_bit_string,
    encode_character_string,
    encode_enumerated,
    encode_null,
    encode_object_id,
    encode_real,
    encode_unsigned,
    opening_tag,
)

ERROR_CLASS_DEVICE = 0
ERROR_CLASS_OBJECT = 1
ERROR_CLASS_PROPERTY = 2
ERROR_CLASS_SERVICES = 5

ERROR_UNKNOWN_OBJECT = 31
ERROR_UNKNOWN_PROPERTY = 32
ERROR_WRITE_ACCESS_DENIED = 40
ERROR_INVALID_ARRAY_INDEX = 42
ERROR_VALUE_OUT_OF_RANGE = 37
ERROR_INVALID_DATA_TYPE = 9


class BacnetError(Exception):
    """BACnet 错误响应。"""

    def __init__(self, error_class: int, error_code: int) -> None:
        super().__init__(f"bacnet error class={error_class} code={error_code}")
        self.error_class = error_class
        self.error_code = error_code


class ObjectType(IntEnum):
    ANALOG_INPUT = 0
    ANALOG_OUTPUT = 1
    ANALOG_VALUE = 2
    BINARY_INPUT = 3
    BINARY_OUTPUT = 4
    BINARY_VALUE = 5
    DEVICE = 8
    MULTI_STATE_INPUT = 13
    MULTI_STATE_OUTPUT = 14
    MULTI_STATE_VALUE = 19


class PropertyId(IntEnum):
    APPLICATION_SOFTWARE_VERSION = 12
    COV_INCREMENT = 22
    DESCRIPTION = 28
    FIRMWARE_REVISION = 44
    MAX_APDU_LENGTH_ACCEPTED = 62
    MODEL_NAME = 70
    OBJECT_IDENTIFIER = 75
    OBJECT_LIST = 76
    OBJECT_NAME = 77
    OBJECT_TYPE = 79
    PRESENT_VALUE = 85
    PRIORITY_ARRAY = 87
    PROTOCOL_OBJECT_TYPES_SUPPORTED = 96
    PROTOCOL_SERVICES_SUPPORTED = 97
    PROTOCOL_VERSION = 98
    RELINQUISH_DEFAULT = 104
    SEGMENTATION_SUPPORTED = 107
    STATUS_FLAGS = 111
    SYSTEM_STATUS = 112
    UNITS = 117
    VENDOR_IDENTIFIER = 120
    VENDOR_NAME = 121
    PROTOCOL_REVISION = 139


UNITS_DEGREES_CELSIUS = 62
UNITS_PERCENT = 98


def _short_name(object_type: ObjectType) -> str:
    return {
        ObjectType.ANALOG_INPUT: "AI",
        ObjectType.ANALOG_OUTPUT: "AO",
        ObjectType.ANALOG_VALUE: "AV",
        ObjectType.BINARY_INPUT: "BI",
        ObjectType.BINARY_OUTPUT: "BO",
        ObjectType.BINARY_VALUE: "BV",
        ObjectType.MULTI_STATE_INPUT: "MSI",
        ObjectType.MULTI_STATE_OUTPUT: "MSO",
        ObjectType.MULTI_STATE_VALUE: "MSV",
        ObjectType.DEVICE: "DEV",
    }[object_type]


@dataclass
class SimObject:
    """一个模拟对象；模拟量使用 REAL，二进制/多态量使用 ENUMERATED。"""

    object_type: ObjectType
    instance: int
    name: str
    commandable: bool = False
    units: int = UNITS_DEGREES_CELSIUS
    description: str = ""
    pattern: str = "sine"
    phase: float = 0.0
    max_multi_state: int = 8
    simulated_value: float | int = 0.0
    priority_array: list[float | int | None] = field(default_factory=lambda: [None] * 16)
    elapsed: float = 0.0

    @property
    def is_analog(self) -> bool:
        return self.object_type in (
            ObjectType.ANALOG_INPUT,
            ObjectType.ANALOG_OUTPUT,
            ObjectType.ANALOG_VALUE,
        )

    @property
    def is_binary(self) -> bool:
        return self.object_type in (
            ObjectType.BINARY_INPUT,
            ObjectType.BINARY_OUTPUT,
            ObjectType.BINARY_VALUE,
        )

    @property
    def is_multi_state(self) -> bool:
        return self.object_type in (
            ObjectType.MULTI_STATE_INPUT,
            ObjectType.MULTI_STATE_OUTPUT,
            ObjectType.MULTI_STATE_VALUE,
        )

    def tick(self, seconds: float, rng: random.Random) -> None:
        self.elapsed += seconds
        if self.is_analog:
            if self.pattern == "random":
                self.simulated_value = round(rng.uniform(18.0, 28.0), 2)
            elif self.pattern == "counter":
                self.simulated_value = round(float(self.simulated_value) + seconds * 0.5, 2)
            else:
                self.simulated_value = round(
                    22.0 + 4.0 * math.sin(self.elapsed / 30.0 + self.phase), 2
                )
        elif self.is_binary:
            if self.pattern == "random":
                self.simulated_value = 1 if rng.random() < 0.5 else 0
            else:
                self.simulated_value = 1 if int(self.elapsed // 30) % 2 == 0 else 0
        elif self.is_multi_state:
            self.simulated_value = 1 + int(self.elapsed / 10) % max(1, self.max_multi_state)

    def present_value(self) -> float | int:
        if self.commandable:
            for value in self.priority_array:
                if value is not None:
                    return value
        return self.simulated_value

    def write(self, value: float | int | None, priority: int) -> None:
        if not self.commandable:
            raise BacnetError(ERROR_CLASS_PROPERTY, ERROR_WRITE_ACCESS_DENIED)
        if priority < 1 or priority > 16:
            raise BacnetError(ERROR_CLASS_PROPERTY, ERROR_VALUE_OUT_OF_RANGE)
        if value is None:
            self.priority_array[priority - 1] = None
            return
        if self.is_analog:
            if not isinstance(value, (int, float)):
                raise BacnetError(ERROR_CLASS_PROPERTY, ERROR_INVALID_DATA_TYPE)
            self.priority_array[priority - 1] = float(value)
        elif self.is_binary:
            if value not in (0, 1):
                raise BacnetError(ERROR_CLASS_PROPERTY, ERROR_VALUE_OUT_OF_RANGE)
            self.priority_array[priority - 1] = int(value)
        else:
            if not isinstance(value, int) or value < 1 or value > self.max_multi_state:
                raise BacnetError(ERROR_CLASS_PROPERTY, ERROR_VALUE_OUT_OF_RANGE)
            self.priority_array[priority - 1] = int(value)

    def relinquish_all(self) -> None:
        self.priority_array = [None] * 16


@dataclass
class DeviceObject:
    """设备对象，仅承载设备级属性。"""

    instance: int
    name: str
    object_list: list[tuple[int, int]] = field(default_factory=list)


class ObjectDatabase:
    """对象库：按设备配置生成对象（默认 5 万点也只是一个字典）。"""

    DISTRIBUTION: tuple[tuple[ObjectType, int], ...] = (
        (ObjectType.ANALOG_INPUT, 60),
        (ObjectType.ANALOG_VALUE, 15),
        (ObjectType.BINARY_INPUT, 10),
        (ObjectType.BINARY_VALUE, 5),
        (ObjectType.MULTI_STATE_VALUE, 10),
    )

    def __init__(
        self,
        device_instance: int = 1001,
        device_name: str = "Simulator",
        object_count: int = 20,
        pattern: str = "sine",
        seed: int = 1,
    ) -> None:
        self.rng = random.Random(seed)
        self.device = DeviceObject(device_instance, device_name)
        self.objects: dict[tuple[int, int], SimObject] = {}
        self._generate(object_count, pattern)
        self.device.object_list = [(ObjectType.DEVICE, device_instance)] + [
            (obj.object_type, obj.instance) for obj in self.objects.values()
        ]

    def _generate(self, count: int, pattern: str) -> None:
        counters: dict[ObjectType, int] = {}
        for index in range(count):
            object_type = self._pick_type(index)
            counters[object_type] = counters.get(object_type, 0) + 1
            instance = counters[object_type]
            commandable = object_type in (
                ObjectType.ANALOG_OUTPUT,
                ObjectType.ANALOG_VALUE,
                ObjectType.BINARY_OUTPUT,
                ObjectType.BINARY_VALUE,
                ObjectType.MULTI_STATE_OUTPUT,
                ObjectType.MULTI_STATE_VALUE,
            )
            sim = SimObject(
                object_type=object_type,
                instance=instance,
                name=f"{_short_name(object_type)}-{instance}",
                commandable=commandable,
                pattern=pattern,
                phase=index * 0.37,
                units=(
                    UNITS_PERCENT
                    if object_type == ObjectType.MULTI_STATE_VALUE
                    else UNITS_DEGREES_CELSIUS
                ),
            )
            sim.tick(0.0, self.rng)
            self.objects[(object_type, instance)] = sim

    def _pick_type(self, index: int) -> ObjectType:
        # 轮流分配，保证任何规模下各类对象都存在
        types: list[ObjectType] = []
        for object_type, weight in self.DISTRIBUTION:
            types.extend([object_type] * weight)
        return types[index % len(types)]

    def get(self, object_type: int, instance: int) -> SimObject:
        sim = self.objects.get((int(object_type), instance))
        if sim is None:
            raise BacnetError(ERROR_CLASS_OBJECT, ERROR_UNKNOWN_OBJECT)
        return sim

    def tick(self, seconds: float) -> None:
        for sim in self.objects.values():
            sim.tick(seconds, self.rng)


def _property_id(prop: int) -> PropertyId:
    try:
        return PropertyId(prop)
    except ValueError as exc:
        raise BacnetError(ERROR_CLASS_PROPERTY, ERROR_UNKNOWN_PROPERTY) from exc


def encode_array(elements: list[bytes]) -> bytes:
    return opening_tag(3) + b"".join(elements) + closing_tag(3)


def read_property(database: ObjectDatabase, object_type: int, instance: int, prop: int,
                  array_index: int | None = None) -> bytes:
    """返回编码后的属性值；调用方负责包 ComplexAck 结构。"""
    if int(object_type) == ObjectType.DEVICE:
        return _read_device_property(database, instance, prop, array_index)
    sim = database.get(object_type, instance)
    match _property_id(prop):
        case PropertyId.OBJECT_IDENTIFIER:
            return encode_object_id(sim.object_type, sim.instance)
        case PropertyId.OBJECT_NAME:
            return encode_character_string(sim.name)
        case PropertyId.OBJECT_TYPE:
            return encode_enumerated(sim.object_type)
        case PropertyId.DESCRIPTION:
            return encode_character_string(sim.description)
        case PropertyId.STATUS_FLAGS:
            return encode_bit_string("0000")
        case PropertyId.PRESENT_VALUE:
            if sim.is_analog:
                return encode_real(float(sim.present_value()))
            return encode_enumerated(int(sim.present_value()))
        case PropertyId.UNITS:
            return encode_enumerated(sim.units)
        case PropertyId.PRIORITY_ARRAY:
            return _read_priority_array(sim, array_index)
        case PropertyId.RELINQUISH_DEFAULT:
            if not sim.is_analog:
                raise BacnetError(ERROR_CLASS_PROPERTY, ERROR_UNKNOWN_PROPERTY)
            return encode_real(float(sim.simulated_value))
        case PropertyId.COV_INCREMENT:
            return encode_real(0.1)
        case _:
            raise BacnetError(ERROR_CLASS_PROPERTY, ERROR_UNKNOWN_PROPERTY)


def _read_priority_array(sim: SimObject, array_index: int | None) -> bytes:
    if not sim.commandable:
        raise BacnetError(ERROR_CLASS_PROPERTY, ERROR_UNKNOWN_PROPERTY)
    if array_index is None:
        return encode_array([_priority_element(sim, index) for index in range(16)])
    if array_index == 0:
        return encode_unsigned(16)
    if 1 <= array_index <= 16:
        return _priority_element(sim, array_index - 1)
    raise BacnetError(ERROR_CLASS_PROPERTY, ERROR_INVALID_ARRAY_INDEX)


def _priority_element(sim: SimObject, index: int) -> bytes:
    value = sim.priority_array[index]
    if value is None:
        return encode_null()
    if sim.is_analog:
        return encode_real(float(value))
    return encode_enumerated(int(value))


def _read_device_property(database: ObjectDatabase, instance: int, prop: int,
                          array_index: int | None) -> bytes:
    device = database.device
    if instance != device.instance:
        raise BacnetError(ERROR_CLASS_OBJECT, ERROR_UNKNOWN_OBJECT)
    match _property_id(prop):
        case PropertyId.OBJECT_IDENTIFIER:
            return encode_object_id(ObjectType.DEVICE, device.instance)
        case PropertyId.OBJECT_NAME:
            return encode_character_string(device.name)
        case PropertyId.OBJECT_TYPE:
            return encode_enumerated(ObjectType.DEVICE)
        case PropertyId.SYSTEM_STATUS:
            return encode_enumerated(0)
        case PropertyId.VENDOR_NAME:
            return encode_character_string("BMS Simulators")
        case PropertyId.VENDOR_IDENTIFIER:
            return encode_unsigned(999)
        case PropertyId.MODEL_NAME:
            return encode_character_string("BACnet-Sim")
        case PropertyId.FIRMWARE_REVISION:
            return encode_character_string("1.0.0")
        case PropertyId.APPLICATION_SOFTWARE_VERSION:
            return encode_character_string("1.0.0")
        case PropertyId.PROTOCOL_VERSION:
            return encode_unsigned(22)
        case PropertyId.PROTOCOL_REVISION:
            return encode_unsigned(14)
        case PropertyId.MAX_APDU_LENGTH_ACCEPTED:
            return encode_unsigned(480)
        case PropertyId.SEGMENTATION_SUPPORTED:
            return encode_enumerated(3)
        case PropertyId.PROTOCOL_SERVICES_SUPPORTED:
            return encode_bit_string("0" * 8)
        case PropertyId.PROTOCOL_OBJECT_TYPES_SUPPORTED:
            return encode_bit_string("0" * 8)
        case PropertyId.OBJECT_LIST:
            return _read_object_list(device, array_index)
        case _:
            raise BacnetError(ERROR_CLASS_PROPERTY, ERROR_UNKNOWN_PROPERTY)


def _read_object_list(device: DeviceObject, array_index: int | None) -> bytes:
    if array_index is None:
        return encode_array([encode_object_id(kind, instance) for kind, instance in device.object_list])
    if array_index == 0:
        return encode_unsigned(len(device.object_list))
    if 1 <= array_index <= len(device.object_list):
        kind, instance = device.object_list[array_index - 1]
        return encode_object_id(kind, instance)
    raise BacnetError(ERROR_CLASS_PROPERTY, ERROR_INVALID_ARRAY_INDEX)


def write_property(database: ObjectDatabase, object_type: int, instance: int, prop: int,
                   value: object, priority: int | None) -> None:
    if int(object_type) == ObjectType.DEVICE:
        raise BacnetError(ERROR_CLASS_PROPERTY, ERROR_WRITE_ACCESS_DENIED)
    sim = database.get(object_type, instance)
    if prop == PropertyId.PRESENT_VALUE:
        if value is not None and not isinstance(value, (int, float)):
            raise BacnetError(ERROR_CLASS_PROPERTY, ERROR_INVALID_DATA_TYPE)
        sim.write(value, priority or 16)  # type: ignore[arg-type]
        return
    if prop == PropertyId.RELINQUISH_DEFAULT:
        if not sim.commandable or not sim.is_analog:
            raise BacnetError(ERROR_CLASS_PROPERTY, ERROR_WRITE_ACCESS_DENIED)
        if not isinstance(value, (int, float)):
            raise BacnetError(ERROR_CLASS_PROPERTY, ERROR_INVALID_DATA_TYPE)
        sim.simulated_value = float(value)
        return
    raise BacnetError(ERROR_CLASS_PROPERTY, ERROR_WRITE_ACCESS_DENIED)
