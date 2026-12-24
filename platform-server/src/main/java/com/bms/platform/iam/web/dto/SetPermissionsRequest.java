package com.bms.platform.iam.web.dto;

import jakarta.validation.constraints.NotNull;
import java.util.List;

/**
 * PUT /roles/{id}/permissions 请求体。
 */
public record SetPermissionsRequest(@NotNull List<String> permissionCodes) {
}
