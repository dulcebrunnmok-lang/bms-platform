package com.bms.platform.ai.app;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.bms.platform.ai.api.AiErrorCode;
import com.bms.platform.ai.infra.entity.AiAnomalyEntity;
import com.bms.platform.ai.infra.mapper.AiAnomalyMapper;
import com.bms.platform.ai.web.dto.AiDtos.Anomaly;
import com.bms.platform.ai.web.dto.AiDtos.AnomalyInput;
import com.bms.platform.ai.web.dto.AiDtos.FeedbackRequest;
import com.bms.platform.asset.api.PointLookup;
import com.bms.platform.asset.api.PointRef;
import com.bms.platform.asset.api.ProjectLookup;
import com.bms.platform.energy.api.EnergyReportApi;
import com.bms.platform.iam.api.AuditTrail;
import com.bms.platform.shared.error.BizException;
import com.bms.platform.shared.id.SnowflakeIdGenerator;
import com.bms.platform.shared.web.PageResult;
import com.bms.platform.timeseries.api.PointValueType;
import com.bms.platform.timeseries.api.TimeSeriesRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * AI 能耗异常（M13）：平台拉取小时用量与气象点，调用 analytics-service 检测并回写；
 * 分析服务不可用时只记录告警日志，不影响平台其他功能。
 */
@Service
public class AiAnomalyService {

    private static final Logger log = LoggerFactory.getLogger(AiAnomalyService.class);

    private static final int MIN_POINTS = 48;

    private static final List<String> WEATHER_KEYS = List.of("outside-air-temp-sensor");

    private final AiAnomalyMapper anomalyMapper;

    private final EnergyReportApi energyReportApi;

    private final AnalyticsClient analyticsClient;

    private final PointLookup pointLookup;

    private final TimeSeriesRepository timeSeriesRepository;

    private final ProjectLookup projectLookup;

    private final SnowflakeIdGenerator idGenerator;

    private final AuditTrail auditTrail;

    public AiAnomalyService(AiAnomalyMapper anomalyMapper, EnergyReportApi energyReportApi,
            AnalyticsClient analyticsClient, PointLookup pointLookup,
            TimeSeriesRepository timeSeriesRepository, ProjectLookup projectLookup,
            SnowflakeIdGenerator idGenerator, AuditTrail auditTrail) {
        this.anomalyMapper = anomalyMapper;
        this.energyReportApi = energyReportApi;
        this.analyticsClient = analyticsClient;
        this.pointLookup = pointLookup;
        this.timeSeriesRepository = timeSeriesRepository;
        this.projectLookup = projectLookup;
        this.idGenerator = idGenerator;
        this.auditTrail = auditTrail;
    }

    /** 检测最近 30 天并回写；返回新增/更新的异常数。 */
    public int detect(long projectId) {
        ZoneId zone = projectLookup.timezone(projectId);
        OffsetDateTime to = LocalDate.now(zone).plusDays(1).atStartOfDay(zone).toOffsetDateTime();
        OffsetDateTime from = to.minusDays(30);
        List<EnergyReportApi.HourlyUsageRow> usage = energyReportApi.hourly(projectId, "ELECTRICITY",
                from, to);
        if (usage.size() < MIN_POINTS) {
            return 0;
        }
        try {
            List<AnalyticsClient.Detected> detected = analyticsClient.detect(projectId, usage,
                    loadWeather(projectId, from.toInstant(), to.toInstant()));
            int written = 0;
            for (AnalyticsClient.Detected item : detected) {
                written += upsert(projectId, item);
            }
            return written;
        } catch (RuntimeException ex) {
            log.warn("AI 检测服务不可用，跳过本轮：{}", ex.getMessage());
            return 0;
        }
    }

    /** 定时检测（每小时第 10 分钟），项目失败互不影响。 */
    public void detectAllProjects() {
        for (Long projectId : projectLookup.activeProjectIds()) {
            try {
                detect(projectId);
            } catch (RuntimeException ex) {
                log.error("项目 {} AI 检测失败", projectId, ex);
            }
        }
    }

    @Transactional
    public int write(long projectId, List<AnomalyInput> inputs) {
        int written = 0;
        for (AnomalyInput input : inputs) {
            written += upsert(projectId, new AnalyticsClient.Detected(input.meterId(),
                    input.at().toInstant(), input.expectedUsage(), input.actualUsage(),
                    input.score(), input.reason()));
        }
        auditTrail.record("ai:anomaly:write", "ai-anomaly/" + projectId, Map.of("written", written));
        return written;
    }

    public PageResult<Anomaly> list(long projectId, String meterId, OffsetDateTime from,
            OffsetDateTime to, String feedback, int page, int size) {
        QueryWrapper<AiAnomalyEntity> query = new QueryWrapper<AiAnomalyEntity>()
                .eq("project_id", projectId).orderByDesc("at");
        if (meterId != null && !meterId.isBlank()) {
            query.eq("meter_id", meterId.trim());
        }
        if (from != null) {
            query.ge("at", from);
        }
        if (to != null) {
            query.le("at", to);
        }
        if (feedback != null && !feedback.isBlank()) {
            query.eq("feedback", normalizeFeedback(feedback));
        }
        int normalizedPage = Math.max(1, page);
        int normalizedSize = Math.min(200, Math.max(1, size));
        Page<AiAnomalyEntity> result = anomalyMapper.selectPage(
                new Page<>(normalizedPage, normalizedSize), query);
        return new PageResult<>(result.getRecords().stream().map(AiAnomalyService::toView).toList(),
                result.getTotal(), normalizedPage, normalizedSize);
    }

    @Transactional
    public Anomaly feedback(long projectId, long userId, long id, FeedbackRequest request) {
        AiAnomalyEntity entity = anomalyMapper.selectOne(new QueryWrapper<AiAnomalyEntity>()
                .eq("id", id).eq("project_id", projectId));
        if (entity == null) {
            throw new BizException(AiErrorCode.ANOMALY_NOT_FOUND, "异常记录不存在");
        }
        entity.feedback = normalizeFeedback(request.feedback());
        if ("NONE".equals(entity.feedback)) {
            throw new BizException(AiErrorCode.FEEDBACK_INVALID, "请选择确认异常或标记误报");
        }
        entity.feedbackBy = userId;
        entity.feedbackNote = request.note();
        entity.feedbackAt = OffsetDateTime.now(ZoneOffset.UTC);
        anomalyMapper.updateById(entity);
        auditTrail.record("ai:anomaly:feedback", "ai-anomaly/" + id,
                Map.of("feedback", entity.feedback));
        return toView(entity);
    }

    private int upsert(long projectId, AnalyticsClient.Detected detected) {
        AiAnomalyEntity existing = anomalyMapper.selectOne(new QueryWrapper<AiAnomalyEntity>()
                .eq("project_id", projectId)
                .eq("meter_id", detected.meterId())
                .eq("at", OffsetDateTime.ofInstant(detected.at(), ZoneOffset.UTC)));
        if (existing != null) {
            existing.expectedUsage = detected.expectedUsage();
            existing.actualUsage = detected.actualUsage();
            existing.score = detected.score();
            existing.reason = detected.reason();
            anomalyMapper.updateById(existing);
            return 1;
        }
        AiAnomalyEntity entity = new AiAnomalyEntity();
        entity.id = idGenerator.nextId();
        entity.projectId = projectId;
        entity.meterId = detected.meterId();
        entity.at = OffsetDateTime.ofInstant(detected.at(), ZoneOffset.UTC);
        entity.expectedUsage = detected.expectedUsage();
        entity.actualUsage = detected.actualUsage();
        entity.score = detected.score();
        entity.reason = detected.reason();
        entity.feedback = "NONE";
        entity.createdAt = OffsetDateTime.now(ZoneOffset.UTC);
        anomalyMapper.insert(entity);
        return 1;
    }

    private List<AnalyticsClient.WeatherSample> loadWeather(long projectId, Instant from, Instant to) {
        List<PointRef> points = pointLookup.findBySemanticKeys(projectId, WEATHER_KEYS);
        if (points.isEmpty()) {
            return List.of();
        }
        PointRef weather = points.get(0);
        if (!PointValueType.ANALOG.name().equals(weather.valueType())) {
            return List.of();
        }
        return timeSeriesRepository.queryRaw(weather.id(), PointValueType.ANALOG,
                        from.toEpochMilli(), to.toEpochMilli()).stream()
                .map(value -> new AnalyticsClient.WeatherSample(value.tsMillis(), value.value()))
                .toList();
    }

    private static String normalizeFeedback(String feedback) {
        String value = feedback == null ? "" : feedback.trim().toUpperCase();
        if (!"NONE".equals(value) && !"CONFIRMED".equals(value) && !"FALSE_POSITIVE".equals(value)) {
            throw new BizException(AiErrorCode.FEEDBACK_INVALID, "feedback 只能是 CONFIRMED 或 FALSE_POSITIVE");
        }
        return value;
    }

    private static Anomaly toView(AiAnomalyEntity entity) {
        return new Anomaly(entity.id, entity.meterId, entity.at, entity.expectedUsage,
                entity.actualUsage, entity.score, entity.reason, entity.feedback, entity.feedbackBy);
    }
}
