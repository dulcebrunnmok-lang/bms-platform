package com.bms.platform.asset.api;

/**
 * 点位基础信息（M05 实时与历史查询使用）。
 *
 * <p>值类型以字符串暴露，避免其他模块依赖 {@code asset.domain}（dev-conventions 2.1-1）。
 *
 * @param id        点位 ID
 * @param spaceId   所属空间；为空表示只挂在设备上
 * @param valueType {@code ANALOG / DIGITAL / ENUM / ACCUM}
 * @param unit      工程单位，可为空
 */
public record PointRef(long id, Long spaceId, String valueType, String unit) {
}
