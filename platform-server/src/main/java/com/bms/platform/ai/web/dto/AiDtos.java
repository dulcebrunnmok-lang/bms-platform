package com.bms.platform.ai.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.OffsetDateTime;

/** AI 异常接口 DTO（M13）。 */
public final class AiDtos {

    private AiDtos() {
    }

    public record AnomalyInput(@NotBlank String meterId, @NotNull OffsetDateTime at,
            BigDecimal expectedUsage, BigDecimal actualUsage, BigDecimal score, String reason) {
    }

    public record FeedbackRequest(@NotBlank String feedback, String note) {
    }

    public record Anomaly(long id, String meterId, OffsetDateTime at, BigDecimal expectedUsage,
            BigDecimal actualUsage, BigDecimal score, String reason, String feedback, Long feedbackBy) {
    }
}
