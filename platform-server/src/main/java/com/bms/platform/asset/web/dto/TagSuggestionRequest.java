package com.bms.platform.asset.web.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * 标签推荐请求体（contracts/openapi/assets.yaml {@code suggestPointTags}）。
 */
public record TagSuggestionRequest(
        @NotEmpty @Size(max = 500) List<String> pointIds) {
}
