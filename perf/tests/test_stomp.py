from __future__ import annotations

from perflib.stomp import StompFrame, encode_frame, parse_frames


def test_encode_and_parse_roundtrip() -> None:
    raw = encode_frame("SEND", {"destination": "/app/rt.subscribe"}, '{"viewId":"v1","pointIds":["1"]}')
    frames, rest = parse_frames(raw)
    assert rest == ""
    assert len(frames) == 1
    frame = frames[0]
    assert frame.command == "SEND"
    assert frame.headers["destination"] == "/app/rt.subscribe"
    assert frame.json() == {"viewId": "v1", "pointIds": ["1"]}


def test_parse_multiple_frames_and_partial_buffer() -> None:
    first = encode_frame("MESSAGE", {"destination": "/user/queue/rt"}, '{"t":"rt","items":[]}')
    second = encode_frame("MESSAGE", {"destination": "/user/queue/rt"}, '{"t":"rt.ack","accepted":1}')
    frames, rest = parse_frames(first + second + "MESSAGE\n\n")
    assert [frame.command for frame in frames] == ["MESSAGE", "MESSAGE"]
    assert frames[1].json()["accepted"] == 1
    assert rest == "MESSAGE\n\n"


def test_parse_utf8_body() -> None:
    frame = encode_frame("MESSAGE", {}, "{\"viewId\":\"画面-1\"}")
    frames, _ = parse_frames(frame)
    assert frames[0].json()["viewId"] == "画面-1"


def test_stomp_frame_defaults() -> None:
    frame = StompFrame("CONNECTED")
    assert frame.headers == {}
    assert frame.body == ""
