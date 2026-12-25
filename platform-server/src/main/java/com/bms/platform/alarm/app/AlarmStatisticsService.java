package com.bms.platform.alarm.app;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.bms.platform.alarm.api.AlarmStatisticsApi;
import com.bms.platform.alarm.infra.entity.AlarmEventEntity;
import com.bms.platform.alarm.infra.mapper.AlarmEventMapper;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

/** 告警统计实现：报表按周期汇总 {@code alarm_event}（只读）。 */
@Service
public class AlarmStatisticsService implements AlarmStatisticsApi {

    private final AlarmEventMapper eventMapper;

    public AlarmStatisticsService(AlarmEventMapper eventMapper) {
        this.eventMapper = eventMapper;
    }

    @Override
    public AlarmStatistics summarize(long projectId, Instant from, Instant to) {
        List<AlarmEventEntity> events = eventMapper.selectList(new QueryWrapper<AlarmEventEntity>()
                .eq("project_id", projectId)
                .ge("triggered_at", OffsetDateTime.ofInstant(from, ZoneOffset.UTC))
                .lt("triggered_at", OffsetDateTime.ofInstant(to, ZoneOffset.UTC)));
        Map<Integer, Integer> byLevel = new TreeMap<>();
        Map<String, Integer> byStatus = new LinkedHashMap<>();
        Map<String, Integer> ruleCounts = new LinkedHashMap<>();
        for (AlarmEventEntity event : events) {
            int level = event.getLevel() == null ? 0 : event.getLevel();
            byLevel.merge(level, 1, Integer::sum);
            String status = event.getStatus() == null ? "UNKNOWN" : event.getStatus().name();
            byStatus.merge(status, 1, Integer::sum);
            String rule = event.getRuleName() == null || event.getRuleName().isBlank()
                    ? (event.getRuleId() != null && event.getRuleId() == 0L ? "网关离线" : "未命名规则")
                    : event.getRuleName();
            ruleCounts.merge(rule, 1, Integer::sum);
        }
        List<RuleCount> byRule = ruleCounts.entrySet().stream()
                .sorted(Map.Entry.<String, Integer>comparingByValue(Comparator.reverseOrder()))
                .limit(20)
                .map(entry -> new RuleCount(entry.getKey(), entry.getValue()))
                .collect(Collectors.toList());
        return new AlarmStatistics(events.size(), byLevel, byStatus, byRule);
    }
}
