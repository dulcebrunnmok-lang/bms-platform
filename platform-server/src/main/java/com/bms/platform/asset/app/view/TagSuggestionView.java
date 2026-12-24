package com.bms.platform.asset.app.view;

import java.util.List;

/**
 * 标签推荐结果（contracts/openapi/assets.yaml 的 TagSuggestion）：只作建议，人工确认后写入点位。
 */
public record TagSuggestionView(Long pointId, List<String> suggestedMarkers, double confidence) {
}
