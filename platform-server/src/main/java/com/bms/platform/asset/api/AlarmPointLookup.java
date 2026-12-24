package com.bms.platform.asset.api;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 告警规则的点位查询（M07）：语义选择器匹配与点位属性读取。
 */
public interface AlarmPointLookup {

    Optional<AlarmPointRef> find(long projectId, long pointId);

    /**
     * 按语义选择器匹配点位（contracts/schemas/alarm_rule.selector.schema.json）。
     *
     * <p>选择器为空或没有可用条件时返回空列表（宁可少匹配，不误报）。
     */
    List<AlarmPointRef> match(long projectId, Map<String, Object> selector);
}
