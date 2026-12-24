"""BACnet 标签编解码单元测试（T20）。"""

from __future__ import annotations

import struct

import pytest

from bms_simulators.bacnet.tags import (
    APP_ENUMERATED,
    APP_OBJECT_ID,
    Reader,
    closing_tag,
    decode_object_id,
    encode,
    encode_bit_string,
    encode_boolean,
    encode_character_string,
    encode_enumerated,
    encode_null,
    encode_object_id,
    encode_real,
    encode_unsigned,
    opening_tag,
)


def test_unsigned_roundtrip() -> None:
    reader = Reader(encode_unsigned(0) + encode_unsigned(300) + encode_unsigned(70000))
    assert reader.read_application_value() == 0
    assert reader.read_application_value() == 300
    assert reader.read_application_value() == 70000


def test_real_roundtrip() -> None:
    reader = Reader(encode_real(21.5))
    assert reader.read_application_value() == pytest.approx(21.5)


def test_boolean_uses_tag_header_value() -> None:
    reader = Reader(encode_boolean(True) + encode_boolean(False))
    assert reader.read_application_value() is True
    assert reader.read_application_value() is False


def test_object_id_roundtrip() -> None:
    payload = encode_object_id(0, 1001)
    assert decode_object_id(payload[1:]) == (0, 1001)
    assert Reader(payload).read_application_value() == (0, 1001)


def test_character_string_roundtrip() -> None:
    assert Reader(encode_character_string("AHU-1")).read_application_value() == "AHU-1"


def test_bit_string_roundtrip() -> None:
    payload = Reader(encode_bit_string("1010")).read_application_value()
    assert payload[0] == 4  # 未使用位数
    assert payload[1] == 0b10100000


def test_context_opening_and_closing() -> None:
    data = opening_tag(3) + encode_real(1.5) + closing_tag(3)
    reader = Reader(data)
    reader.expect_opening(3)
    assert reader.read_application_value() == pytest.approx(1.5)
    reader.expect_closing(3)
    assert reader.eof()


def test_context_unsigned_with_explicit_tag() -> None:
    data = encode(6, struct.pack(">I", 123456), context=True)
    reader = Reader(data)
    assert reader.read_context_unsigned(6) == 123456


def test_extended_length_character_string() -> None:
    text = "x" * 300
    reader = Reader(encode_character_string(text))
    assert reader.read_application_value() == text


def test_enumerated_and_null() -> None:
    reader = Reader(encode_enumerated(3) + encode_null())
    assert reader.read_application_value() == 3
    assert reader.read_application_value() is None
    assert encode(APP_ENUMERATED, b"\x03")[0] >> 4 == APP_ENUMERATED
    assert encode(APP_OBJECT_ID, b"\x00\x00\x00\x01")[0] >> 4 == APP_OBJECT_ID
