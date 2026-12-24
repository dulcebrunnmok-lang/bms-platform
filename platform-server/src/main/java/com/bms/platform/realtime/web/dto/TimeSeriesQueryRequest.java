package com.bms.platform.realtime.web.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * 历史曲线查询（realtime.yaml 的 TimeSeriesQuery）。
 *
 * @param resolution AUTO / RAW / 1m / 15m / 1h / 1d；为空按 AUTO
 * @param agg        AVG / MIN / MAX / FIRST / LAST；仅降采样时生效
 * @param maxPoints  单条曲线的最大点数，默认 2000
 */
public record TimeSeriesQueryRequest(
        @NotEmpty @Size(max = 50) List<String> pointIds,
        @NotNull OffsetDateTime from,
        @NotNull OffsetDateTime to,
        String resolution,
        String agg,
        @Min(1) @Max(5000) Integer maxPoints) {
}
