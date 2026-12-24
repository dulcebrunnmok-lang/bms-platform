package com.bms.ingest.domain;

/**
 * 点位变化事件（domain-model 第 11 节）：Redis Stream {@code ev:pt:{projectId}} 的一条记录。
 *
 * <p>只在“值或质量码发生变化”时发布；心跳重复值不产生事件，避免告警和推送被无变化的点淹没。
 *
 * @param previousValue 上一个值；首次上报时为 {@code null}
 * @param hasPrevious   是否存在上一个快照（区分“首次上报”和“上一个值为 null”）
 */
public record PointChange(
        long pointId,
        Double value,
        long tsMillis,
        int quality,
        Double previousValue,
        boolean hasPrevious) {
}
