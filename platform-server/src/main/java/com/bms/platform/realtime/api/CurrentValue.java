package com.bms.platform.realtime.api;

/**
 * 点位当前值快照（M05 → M06/M07/M09）。
 *
 * @param pointId   点位 ID
 * @param value     当前值；通讯失败时为空
 * @param quality   质量码位掩码（domain-model 7.3），0 表示正常
 * @param tsMillis  设备侧采样时间（Unix 毫秒）
 */
public record CurrentValue(long pointId, Double value, int quality, long tsMillis) {

    /** 质量码正常且有值（互锁等控制判断只接受这种值）。 */
    public boolean usable() {
        return quality == 0 && value != null;
    }
}
