package com.bms.platform.asset.web.dto;

import java.util.List;

/**
 * 点位批量导入校验报告（contracts/openapi/assets.yaml 的 ImportReport）。
 */
public record ImportReportResponse(
        String importToken,
        int total,
        int validCount,
        int invalidCount,
        List<ImportErrorResponse> errors) {

    public record ImportErrorResponse(int row, String field, String message) {
    }
}
