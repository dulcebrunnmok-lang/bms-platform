package com.bms.platform.alarm.app;

import java.util.List;
import java.util.Map;

/**
 * 创建/修改通知策略的命令。
 */
public record NotifyPolicyUpsertCommand(
        String name,
        List<Map<String, Object>> channels,
        Integer escalateAfterMinutes,
        Boolean enabled) {
}
