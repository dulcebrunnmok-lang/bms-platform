package com.bms.platform.asset.api;

/**
 * 逻辑设备的语义信息（组态模板画面运行时解析使用，M10）。
 *
 * @param id        设备 ID
 * @param code      设备编码
 * @param equipType 设备类型，如 {@code ahu}
 */
public record EquipmentRef(long id, String code, String equipType) {
}
