package com.bms.platform.alarm.api;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * 告警统计（M11 报表使用）：按时间范围汇总告警数量、级别、状态与规则分布。
 */
public interface AlarmStatisticsApi {

    AlarmStatistics summarize(long projectId, Instant from, Instant to);

    /**
     * @param total    范围内产生的告警总数
     * @param byLevel  级别 → 数量（1~4）
     * @param byStatus 状态 → 数量
     * @param byRule   规则分布（按数量降序，最多 20 条）
     */
    record AlarmStatistics(int total, Map<Integer, Integer> byLevel, Map<String, Integer> byStatus,
            List<RuleCount> byRule) {
    }

    record RuleCount(String ruleName, int count) {
    }
}
