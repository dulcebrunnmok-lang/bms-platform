package com.bms.platform.alarm.app.view;

import java.util.List;

/**
 * 规则预览结果（contracts/openapi/alarm.yaml 的 RulePreview）。
 */
public record RulePreviewView(long ruleId, int matchedCount, List<MatchedPoint> points) {

    /**
     * 匹配到的点位。
     */
    public record MatchedPoint(long pointId, String code, String semanticKey, Long equipId) {
    }
}
