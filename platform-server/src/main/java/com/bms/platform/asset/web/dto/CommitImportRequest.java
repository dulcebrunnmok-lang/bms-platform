package com.bms.platform.asset.web.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * 批量导入第二阶段请求体（contracts/openapi/assets.yaml {@code commitPointImport}）。
 */
public record CommitImportRequest(@NotBlank String importToken) {
}
