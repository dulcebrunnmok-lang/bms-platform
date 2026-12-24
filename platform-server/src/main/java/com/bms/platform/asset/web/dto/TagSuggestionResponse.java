package com.bms.platform.asset.web.dto;

import java.util.List;

/**
 * 标签推荐结果（contracts/openapi/assets.yaml 的 TagSuggestion）。
 */
public record TagSuggestionResponse(String pointId, List<String> suggestedMarkers, double confidence) {
}
