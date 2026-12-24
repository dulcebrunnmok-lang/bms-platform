package com.bms.platform.alarm.web.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

/**
 * 告警接口的请求体（contracts/openapi/alarm.yaml）。
 */
public final class AlarmDtos {

    private AlarmDtos() {
    }

    public record RuleUpsertRequest(
            @NotBlank @Size(max = 128) String name,
            @NotBlank String scopeKind,
            String pointId,
            Map<String, Object> selector,
            @NotNull String ruleType,
            @NotNull Map<String, Object> params,
            @Min(1) @Max(4) int level,
            String notifyPolicyId,
            Boolean enabled,
            Integer version) {
    }

    public record AlarmHandleRequest(@Size(max = 500) String note) {
    }

    public record BatchAckRequest(@NotNull @Size(min = 1, max = 200) List<String> ids,
            @Size(max = 500) String note) {
    }

    public record ShelfUpsertRequest(
            List<String> pointIds,
            List<String> equipIds,
            @NotBlank @Size(max = 500) String reason,
            @NotNull OffsetDateTime beginsAt,
            @NotNull OffsetDateTime endsAt) {
    }

    public record RuleResponse(
            String id,
            String projectId,
            String name,
            String scopeKind,
            String pointId,
            Map<String, Object> selector,
            String ruleType,
            Map<String, Object> params,
            int level,
            String notifyPolicyId,
            boolean enabled,
            int matchedPointCount,
            int version,
            OffsetDateTime createdAt,
            OffsetDateTime updatedAt) {
    }

    public record RulePage(List<RuleResponse> items, long total, int page, int size) {
    }

    public record RulePreviewResponse(String ruleId, int matchedCount, List<MatchedPoint> points) {
    }

    public record MatchedPoint(String pointId, String code, String semanticKey, String equipId) {
    }

    public record AlarmEventResponse(
            String id,
            String projectId,
            String ruleId,
            String pointId,
            String equipId,
            String gatewayId,
            int level,
            String status,
            Double triggerValue,
            OffsetDateTime triggeredAt,
            OffsetDateTime clearedAt,
            OffsetDateTime ackedAt,
            String ackedBy,
            OffsetDateTime closedAt,
            String suppressedBy,
            int occurrenceCount,
            String source,
            String note,
            String ackNote,
            String ruleName,
            String pointName) {
    }

    public record AlarmHistoryPage(List<AlarmEventResponse> items, String nextCursor) {
    }

    public record BatchAckResponse(int succeeded, int failed) {
    }

    public record ShelfResponse(
            String id,
            String projectId,
            List<String> pointIds,
            List<String> equipIds,
            String reason,
            OffsetDateTime beginsAt,
            OffsetDateTime endsAt,
            String createdBy,
            OffsetDateTime createdAt) {
    }

    public record NotifyPolicyUpsertRequest(
            @NotBlank @Size(max = 128) String name,
            @NotNull List<Map<String, Object>> channels,
            Integer escalateAfterMinutes,
            Boolean enabled) {
    }

    public record NotifyPolicyResponse(
            String id,
            String projectId,
            String name,
            List<Map<String, Object>> channels,
            Integer escalateAfterMinutes,
            boolean enabled,
            OffsetDateTime createdAt,
            OffsetDateTime updatedAt) {
    }
}
