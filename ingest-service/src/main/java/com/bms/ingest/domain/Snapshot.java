package com.bms.ingest.domain;

/**
 * 实时快照（domain-model 第 11 节）：Redis 键 {@code rt:pt:{pointId}} 的内容。
 *
 * @param value 值；通讯失败时为 {@code null}
 * @param ts    设备侧采样时间
 * @param rts   平台接收时间，STALE 扫描据此判断“多久没有更新”
 */
public record Snapshot(long pointId, Double value, long tsMillis, int quality, long rtsMillis) {

    public Snapshot withQuality(int newQuality) {
        return new Snapshot(pointId, value, tsMillis, newQuality, rtsMillis);
    }
}
