package com.bms.platform.iam.web.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.List;

/**
 * PUT /roles/{id}/data-scopes 请求体。
 */
public record SetDataScopesRequest(@NotNull List<@Valid Scope> scopes) {

    /**
     * 单条数据权限：{@code spaceId} 为空表示整个项目。
     */
    public record Scope(@NotBlank String projectId, String spaceId) {
    }
}
