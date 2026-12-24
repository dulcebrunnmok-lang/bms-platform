"""BACnet 应用层编码工具（T20）：标签、基础数据类型与读写游标。"""

from __future__ import annotations

import struct
from dataclasses import dataclass
from typing import Any

APP_NULL = 0
APP_BOOLEAN = 1
APP_UNSIGNED = 2
APP_SIGNED = 3
APP_REAL = 4
APP_DOUBLE = 5
APP_OCTET_STRING = 6
APP_CHARACTER_STRING = 7
APP_BIT_STRING = 8
APP_ENUMERATED = 9
APP_DATE = 10
APP_TIME = 11
APP_OBJECT_ID = 12

PRIMITIVE = "primitive"
OPENING = "opening"
CLOSING = "closing"


class BacnetTagError(ValueError):
    """标签编码错误。"""


def _header(tag: int, context: bool, length: int) -> bytes:
    base = (tag << 4) | (0x08 if context else 0x00)
    if length <= 4:
        return bytes([base | length])
    if length <= 253:
        return bytes([base | 0x05, length])
    if length <= 0xFFFF:
        return bytes([base | 0x05, 0xFE, (length >> 8) & 0xFF, length & 0xFF])
    return bytes([base | 0x05, 0xFF]) + struct.pack(">I", length)


def encode(tag: int, payload: bytes, context: bool = False) -> bytes:
    return _header(tag, context, len(payload)) + payload


def encode_null(context: bool = False, tag: int = 0) -> bytes:
    if context:
        return _header(tag, True, 0)
    return bytes([APP_NULL << 4])


def encode_boolean(value: bool, context: bool = False, tag: int = APP_BOOLEAN) -> bytes:
    if context:
        return bytes([(tag << 4) | 0x08 | (1 if value else 0)])
    return bytes([(APP_BOOLEAN << 4) | (1 if value else 0)])


def encode_unsigned(value: int, context: bool = False, tag: int = APP_UNSIGNED) -> bytes:
    payload = value.to_bytes(max(1, (value.bit_length() + 7) // 8), "big")
    return encode(tag, payload, context)


def encode_signed(value: int, context: bool = False, tag: int = APP_SIGNED) -> bytes:
    length = max(1, (value.bit_length() + 8) // 8)
    return encode(tag, value.to_bytes(length, "big", signed=True), context)


def encode_enumerated(value: int, context: bool = False, tag: int = APP_ENUMERATED) -> bytes:
    return encode_unsigned(value, context, tag)


def encode_real(value: float, context: bool = False, tag: int = APP_REAL) -> bytes:
    return encode(tag, struct.pack(">f", value), context)


def encode_double(value: float) -> bytes:
    return encode(APP_DOUBLE, struct.pack(">d", value))


def encode_character_string(text: str) -> bytes:
    # 字符集 0（ANSI X3.4）在实践中被各家当作 UTF-8 兼容；ASCII 名称可互操作
    return encode(APP_CHARACTER_STRING, b"\x00" + text.encode("utf-8", errors="replace"))


def encode_octet_string(payload: bytes) -> bytes:
    return encode(APP_OCTET_STRING, payload)


def encode_bit_string(bits: str) -> bytes:
    payload = bytearray((len(bits) + 7) // 8 + 1)
    payload[0] = (8 - len(bits) % 8) % 8
    for index, bit in enumerate(bits):
        if bit == "1":
            payload[1 + index // 8] |= 1 << (7 - index % 8)
    return encode(APP_BIT_STRING, bytes(payload))


def encode_object_id(object_type: int, instance: int) -> bytes:
    return encode(APP_OBJECT_ID, struct.pack(">I", ((object_type & 0x3FF) << 22) | (instance & 0x3FFFFF)))


def encode_context_object_id(tag: int, object_type: int, instance: int) -> bytes:
    return encode(tag, struct.pack(">I", ((object_type & 0x3FF) << 22) | (instance & 0x3FFFFF)), True)


def decode_object_id(payload: bytes) -> tuple[int, int]:
    value = int.from_bytes(payload, "big")
    return (value >> 22) & 0x3FF, value & 0x3FFFFF


def opening_tag(tag: int) -> bytes:
    return bytes([(tag << 4) | 0x08 | 0x06])


def closing_tag(tag: int) -> bytes:
    return bytes([(tag << 4) | 0x08 | 0x07])


def encode_constructed(tag: int, content: bytes) -> bytes:
    return opening_tag(tag) + content + closing_tag(tag)


@dataclass(slots=True)
class TagHeader:
    number: int
    context: bool
    length: int
    kind: str = PRIMITIVE


class Reader:
    """按标签顺序读取 BACnet 编码数据。"""

    def __init__(self, data: bytes) -> None:
        self.data = data
        self.pos = 0

    def eof(self) -> bool:
        return self.pos >= len(self.data)

    def mark(self) -> int:
        return self.pos

    def reset(self, position: int) -> None:
        self.pos = position

    def read_tag(self) -> TagHeader:
        if self.eof():
            raise BacnetTagError("数据已结束")
        first = self.data[self.pos]
        self.pos += 1
        number = first >> 4
        context = bool(first & 0x08)
        lvt = first & 0x07
        if lvt <= 4:
            return TagHeader(number, context, lvt)
        if lvt == 5:
            if self.eof():
                raise BacnetTagError("扩展长度缺失")
            extended = self.data[self.pos]
            self.pos += 1
            if extended < 254:
                return TagHeader(number, context, extended)
            size = 2 if extended == 254 else 4
            if self.pos + size > len(self.data):
                raise BacnetTagError("扩展长度不完整")
            length = int.from_bytes(self.data[self.pos: self.pos + size], "big")
            self.pos += size
            return TagHeader(number, context, length)
        return TagHeader(number, context, 0, OPENING if lvt == 6 else CLOSING)

    def read_payload(self, header: TagHeader) -> bytes:
        end = self.pos + header.length
        if end > len(self.data):
            raise BacnetTagError("标签内容不完整")
        payload = self.data[self.pos: end]
        self.pos = end
        return payload

    def expect(self, number: int, context: bool = True, kind: str = PRIMITIVE) -> TagHeader:
        header = self.read_tag()
        if header.number != number or header.context != context or header.kind != kind:
            raise BacnetTagError(
                f"期望 tag={number} context={context} kind={kind}，实际 {header}"
            )
        return header

    def expect_opening(self, number: int) -> None:
        self.expect(number, True, OPENING)

    def expect_closing(self, number: int) -> None:
        self.expect(number, True, CLOSING)

    def read_context_unsigned(self, number: int) -> int:
        header = self.expect(number)
        return int.from_bytes(self.read_payload(header), "big")

    def read_context_object_id(self, number: int) -> tuple[int, int]:
        header = self.expect(number)
        return decode_object_id(self.read_payload(header))

    def read_application_value(self) -> Any:
        header = self.read_tag()
        if header.context:
            raise BacnetTagError("期望应用标签")
        return self._decode_application(header)

    def _decode_application(self, header: TagHeader) -> Any:
        number = header.number
        if number == APP_NULL:
            return None
        if number == APP_BOOLEAN:
            return bool(header.length)
        payload = self.read_payload(header)
        match number:
            case 2:
                return int.from_bytes(payload, "big")
            case 3:
                return int.from_bytes(payload, "big", signed=True)
            case 4:
                return struct.unpack(">f", payload)[0]
            case 5:
                return struct.unpack(">d", payload)[0]
            case 6:
                return bytes(payload)
            case 7:
                return payload[1:].decode("utf-8", errors="replace") if payload else ""
            case 8:
                return payload
            case 9:
                return int.from_bytes(payload, "big")
            case 12:
                return decode_object_id(payload)
            case _:
                return bytes(payload)
