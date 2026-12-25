package com.bms.platform.energy.app;

import com.bms.platform.energy.domain.DataAnomaly;
import com.bms.platform.energy.domain.HourlyUsage;
import com.bms.platform.energy.domain.UsageFiller;
import java.util.List;
import java.util.Map;

/**
 * 一个计量表在指定区间内的小时计算结果（含日结算所需的溯源信息）。
 */
public record MeterHourlyResult(long meterId, List<HourlyUsage> hours, Map<Long, Double> boundaries,
        List<Long> ratioVersionIds, List<Long> replacementIds, List<UsageFiller.FillWindow> fillWindows,
        List<DataAnomaly> anomalies, Double startReading, Double endReading) {
}
