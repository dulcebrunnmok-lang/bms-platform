package com.bms.platform.timeseries.api;

/**
 * 一条待写入的时序采样，对应 domain-model.md 10.2 的原始超级表一行。
 *
 * <p>时间统一使用 Unix 毫秒：{@code tsMillis} 为设备侧时间，{@code rtsMillis} 为平台接收时间
 * （用于分析延迟与补传）。
 *
 * @param projectId 项目 ID（超级表标签）
 * @param pointId   点位 ID（子表 t_{pointId}）
 * @param gatewayId 网关 ID（超级表标签）
 * @param type      值类型，决定写入哪张原始超级表
 * @param tsMillis  设备时间戳（Unix 毫秒）
 * @param rtsMillis 平台接收时间戳（Unix 毫秒）
 * @param value     值：ANALOG/ACCUM 为浮点，DIGITAL/ENUM 为整数（存放于 double）
 * @param quality   质量码位掩码，见 {@link QualityCodes}
 */
public record PointSample(
        long projectId,
        long pointId,
        long gatewayId,
        PointValueType type,
        long tsMillis,
        long rtsMillis,
        double value,
        int quality) {

    public boolean isBackfill() {
        return QualityCodes.isBackfill(quality);
    }
}
