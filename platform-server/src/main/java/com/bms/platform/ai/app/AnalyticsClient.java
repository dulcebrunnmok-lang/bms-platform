package com.bms.platform.ai.app;

import com.bms.platform.energy.api.EnergyReportApi;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/** 调用 analytics-service 的检测接口（M13）。 */
public interface AnalyticsClient {

    List<Detected> detect(long projectId, List<EnergyReportApi.HourlyUsageRow> usage,
            List<WeatherSample> weather);

    record WeatherSample(long ts, double temp) {
    }

    record Detected(String meterId, Instant at, BigDecimal expectedUsage, BigDecimal actualUsage,
            BigDecimal score, String reason) {
    }
}
