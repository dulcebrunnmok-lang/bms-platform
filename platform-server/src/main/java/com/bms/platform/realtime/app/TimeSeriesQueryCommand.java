package com.bms.platform.realtime.app;

import com.bms.platform.realtime.api.RealtimeErrorCode;
import com.bms.platform.realtime.domain.Aggregation;
import com.bms.platform.realtime.domain.ResolutionCodes;
import com.bms.platform.realtime.domain.ResolutionPlan;
import com.bms.platform.shared.error.BizException;
import com.bms.platform.timeseries.api.Resolution;
import java.time.OffsetDateTime;

/**
 * 历史查询参数（api-design.md 3.1），已完成从接口字面量到领域对象的转换与语义校验。
 *
 * @param resolution 请求的精度；{@code null} 表示 AUTO（按 domain-model 10.5 自动选择）
 */
public record TimeSeriesQueryCommand(
        long fromMillis,
        long toMillis,
        Resolution resolution,
        Aggregation aggregation,
        int maxPoints) {

    public TimeSeriesQueryCommand {
        if (fromMillis >= toMillis) {
            throw new BizException(RealtimeErrorCode.INVALID_TIME_RANGE, "from 必须早于 to");
        }
        if (maxPoints < 1 || maxPoints > ResolutionPlan.MAX_MAX_POINTS) {
            throw new BizException(RealtimeErrorCode.TOO_MANY_POINTS,
                    "maxPoints 必须在 1~" + ResolutionPlan.MAX_MAX_POINTS + " 之间");
        }
    }

    /** 从请求参数构造；精度与聚合方式的字面量在这里校验（422）。 */
    public static TimeSeriesQueryCommand of(OffsetDateTime from, OffsetDateTime to, String resolutionCode,
            String aggregationCode, Integer maxPoints) {
        Resolution resolution;
        try {
            resolution = ResolutionCodes.parse(resolutionCode);
        } catch (IllegalArgumentException ex) {
            throw new BizException(RealtimeErrorCode.UNSUPPORTED_RESOLUTION, ex.getMessage());
        }
        Aggregation aggregation;
        try {
            aggregation = Aggregation.parse(aggregationCode);
        } catch (IllegalArgumentException ex) {
            throw new BizException(RealtimeErrorCode.UNSUPPORTED_AGGREGATION, ex.getMessage());
        }
        return new TimeSeriesQueryCommand(from.toInstant().toEpochMilli(), to.toInstant().toEpochMilli(),
                resolution, aggregation,
                maxPoints == null ? ResolutionPlan.DEFAULT_MAX_POINTS : maxPoints);
    }
}
