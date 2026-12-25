package com.bms.platform.report.web.dto;

import jakarta.validation.constraints.NotBlank;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Map;

/** 报表接口 DTO（M11）。 */
public final class ReportDtos {

    private ReportDtos() {
    }

    public record TemplateRequest(@NotBlank String name, @NotBlank String kind, String cronExpr,
            Boolean enabled, Map<String, Object> params, Integer version) {
    }

    public record TemplateResponse(long id, String name, String kind, String cronExpr, boolean enabled,
            Map<String, Object> params, int version) {
    }

    public record GenerateRequest(String templateId, LocalDate periodStart, LocalDate periodEnd) {
    }

    public record GenerateResponse(String reportId, String taskId) {
    }

    public record ReportSummary(long id, String name, String kind, LocalDate periodStart,
            LocalDate periodEnd, String status, String error, OffsetDateTime generatedAt) {
    }

    public record ReportResponse(long id, String name, String kind, LocalDate periodStart,
            LocalDate periodEnd, String status, String error, OffsetDateTime generatedAt,
            Map<String, Object> content) {
    }
}
