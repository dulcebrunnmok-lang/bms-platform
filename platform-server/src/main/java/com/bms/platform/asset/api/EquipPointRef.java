package com.bms.platform.asset.api;

/**
 * 设备下按语义键解析出的点位（组态模板画面运行时使用，M10）。
 *
 * @param id          点位 ID
 * @param semanticKey 语义键，如 {@code supply-air-temp-sensor}
 * @param valueType   {@code ANALOG / DIGITAL / ENUM / ACCUM}
 * @param unit        工程单位，可为空
 */
public record EquipPointRef(long id, String semanticKey, String valueType, String unit) {
}
