"""模拟器配置生成测试（T20）：按配置文件一次生成 5 万点。"""

from __future__ import annotations

from bms_simulators.config import SimulatorConfig, generate_config


def test_generate_50k_points_across_devices() -> None:
    config = generate_config(total_points=50_000, devices=50)
    assert len(config.bacnet) == 50
    assert sum(device.object_count for device in config.bacnet) == 50_000
    assert {device.object_count for device in config.bacnet} == {1000}
    assert config.modbus[0].register_count == 100_000


def test_config_json_roundtrip(tmp_path) -> None:
    config = generate_config(total_points=100, devices=4)
    path = tmp_path / "config.json"
    config.save(path)
    loaded = SimulatorConfig.load(path)
    assert loaded.to_dict() == config.to_dict()
    assert sum(device.object_count for device in loaded.bacnet) == 100


def test_generate_rejects_invalid_input() -> None:
    try:
        generate_config(total_points=0)
    except ValueError as exc:
        assert "total_points" in str(exc)
    else:
        raise AssertionError("应当拒绝 0 点")
