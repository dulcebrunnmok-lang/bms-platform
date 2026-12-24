package com.bms.platform.asset.app.view;

import java.util.List;

/**
 * 点位批量导入校验报告（contracts/openapi/assets.yaml 的 ImportReport）。
 */
public record ImportReportView(
        String importToken,
        int total,
        int validCount,
        int invalidCount,
        List<ImportErrorView> errors) {

    public record ImportErrorView(int row, String field, String message) {
    }
}
