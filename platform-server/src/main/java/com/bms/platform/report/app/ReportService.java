package com.bms.platform.report.app;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.bms.platform.asset.api.ProjectLookup;
import com.bms.platform.iam.api.AuditTrail;
import com.bms.platform.report.api.ReportErrorCode;
import com.bms.platform.report.infra.entity.ReportRecordEntity;
import com.bms.platform.report.infra.entity.ReportTemplateEntity;
import com.bms.platform.report.infra.mapper.ReportRecordMapper;
import com.bms.platform.report.infra.mapper.ReportTemplateMapper;
import com.bms.platform.report.web.dto.ReportDtos.GenerateResponse;
import com.bms.platform.report.web.dto.ReportDtos.ReportResponse;
import com.bms.platform.report.web.dto.ReportDtos.ReportSummary;
import com.bms.platform.report.web.dto.ReportDtos.TemplateRequest;
import com.bms.platform.report.web.dto.ReportDtos.TemplateResponse;
import com.bms.platform.shared.asynctask.AsyncTaskService;
import com.bms.platform.shared.error.BizException;
import com.bms.platform.shared.error.CommonErrorCode;
import com.bms.platform.shared.id.SnowflakeIdGenerator;
import com.bms.platform.shared.web.PageResult;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 报表模板、生成与查询（M11）。生成过程走异步任务，内容保存为 JSONB。 */
@Service
public class ReportService {

    private static final Logger log = LoggerFactory.getLogger(ReportService.class);

    private static final List<String> BUILTIN_NAMES = List.of("能耗日报", "能耗月报", "能耗年报",
            "告警统计", "运行时长日报");

    private final ReportTemplateMapper templateMapper;

    private final ReportRecordMapper recordMapper;

    private final ReportContentGenerator generator;

    private final ReportExporter exporter;

    private final AsyncTaskService asyncTaskService;

    private final SnowflakeIdGenerator idGenerator;

    private final ProjectLookup projectLookup;

    private final AuditTrail auditTrail;

    public ReportService(ReportTemplateMapper templateMapper, ReportRecordMapper recordMapper,
            ReportContentGenerator generator, ReportExporter exporter, AsyncTaskService asyncTaskService,
            SnowflakeIdGenerator idGenerator, ProjectLookup projectLookup, AuditTrail auditTrail) {
        this.templateMapper = templateMapper;
        this.recordMapper = recordMapper;
        this.generator = generator;
        this.exporter = exporter;
        this.asyncTaskService = asyncTaskService;
        this.idGenerator = idGenerator;
        this.projectLookup = projectLookup;
        this.auditTrail = auditTrail;
    }

    public List<TemplateResponse> listTemplates(long projectId) {
        return templateMapper.selectList(new QueryWrapper<ReportTemplateEntity>()
                        .eq("project_id", projectId).eq("deleted", false).orderByAsc("id"))
                .stream().map(ReportService::toTemplate).toList();
    }

    @Transactional
    public TemplateResponse createTemplate(long projectId, long userId, TemplateRequest request) {
        ReportTemplateEntity entity = new ReportTemplateEntity();
        entity.id = idGenerator.nextId();
        entity.projectId = projectId;
        applyTemplate(entity, request);
        entity.createdBy = userId;
        entity.updatedBy = userId;
        entity.createdAt = OffsetDateTime.now(ZoneOffset.UTC);
        entity.updatedAt = entity.createdAt;
        entity.version = 0;
        entity.deleted = false;
        templateMapper.insert(entity);
        auditTrail.record("rpt:template:create", "report-template/" + entity.id,
                Map.of("name", entity.name, "kind", entity.kind));
        return toTemplate(entity);
    }

    @Transactional
    public TemplateResponse updateTemplate(long projectId, long userId, long id, TemplateRequest request) {
        ReportTemplateEntity entity = requireTemplate(projectId, id);
        if (request.version() != null && !request.version().equals(entity.version)) {
            throw new BizException(ReportErrorCode.TEMPLATE_INVALID, "模板已被修改，请刷新后重试");
        }
        applyTemplate(entity, request);
        entity.updatedBy = userId;
        entity.updatedAt = OffsetDateTime.now(ZoneOffset.UTC);
        entity.version = (entity.version == null ? 0 : entity.version) + 1;
        templateMapper.updateById(entity);
        auditTrail.record("rpt:template:update", "report-template/" + id, Map.of("name", entity.name));
        return toTemplate(entity);
    }

    @Transactional
    public void deleteTemplate(long projectId, long userId, long id) {
        ReportTemplateEntity entity = requireTemplate(projectId, id);
        entity.deleted = true;
        entity.updatedBy = userId;
        entity.updatedAt = OffsetDateTime.now(ZoneOffset.UTC);
        templateMapper.updateById(entity);
        auditTrail.record("rpt:template:delete", "report-template/" + id, Map.of("name", entity.name));
    }

    /** 初始化 5 个内置模板（幂等）：能耗日报/月报/年报、告警统计、运行时长日报。 */
    @Transactional
    public List<TemplateResponse> ensureBuiltinTemplates(long projectId, long userId) {
        for (String name : BUILTIN_NAMES) {
            Long count = templateMapper.selectCount(new QueryWrapper<ReportTemplateEntity>()
                    .eq("project_id", projectId).eq("name", name).eq("deleted", false));
            if (count != null && count > 0) {
                continue;
            }
            ReportTemplateEntity entity = new ReportTemplateEntity();
            entity.id = idGenerator.nextId();
            entity.projectId = projectId;
            entity.name = name;
            entity.kind = switch (name) {
                case "能耗月报" -> ReportKind.ENERGY_MONTHLY.name();
                case "能耗年报" -> ReportKind.ENERGY_YEARLY.name();
                case "告警统计" -> ReportKind.ALARM_STAT.name();
                case "运行时长日报" -> ReportKind.RUNTIME_DURATION.name();
                default -> ReportKind.ENERGY_DAILY.name();
            };
            entity.enabled = true;
            entity.params = new LinkedHashMap<String, Object>();
            entity.createdBy = userId;
            entity.createdAt = OffsetDateTime.now(ZoneOffset.UTC);
            entity.updatedAt = entity.createdAt;
            entity.version = 0;
            entity.deleted = false;
            templateMapper.insert(entity);
        }
        auditTrail.record("rpt:template:builtin", "report-template/builtin", Map.of("count", BUILTIN_NAMES.size()));
        return listTemplates(projectId);
    }

    /** 异步生成：先落一条 PENDING 记录，再由任务线程生成内容。 */
    public GenerateResponse generate(long projectId, long userId, String templateIdRaw,
            LocalDate periodStart, LocalDate periodEnd) {
        long templateId = requireId(templateIdRaw, "templateId");
        ReportTemplateEntity template = requireTemplate(projectId, templateId);
        ReportKind kind = ReportKind.parse(template.kind);
        ZoneId zone = projectLookup.timezone(projectId);
        LocalDate today = LocalDate.now(zone);
        ReportKind.Period period = periodStart == null && periodEnd == null
                ? kind.previousPeriod(today)
                : new ReportKind.Period(periodStart, periodEnd);
        if (period.from() == null || period.to() == null) {
            throw new BizException(ReportErrorCode.REPORT_INVALID, "periodStart 与 periodEnd 必须同时提供");
        }
        if (period.from().isAfter(period.to())) {
            throw new BizException(ReportErrorCode.REPORT_INVALID, "periodStart 不能晚于 periodEnd");
        }

        ReportRecordEntity record = new ReportRecordEntity();
        record.id = idGenerator.nextId();
        record.projectId = projectId;
        record.templateId = template.id;
        record.name = template.name + " " + period.from() + " ~ " + period.to();
        record.kind = kind.name();
        record.periodStart = period.from();
        record.periodEnd = period.to();
        record.status = "PENDING";
        record.createdBy = userId;
        record.createdAt = OffsetDateTime.now(ZoneOffset.UTC);
        recordMapper.insert(record);

        long taskId = asyncTaskService.submit(projectId, userId, "REPORT_GENERATE", progress -> {
            ReportRecordEntity patch = new ReportRecordEntity();
            patch.id = record.id;
            patch.status = "RUNNING";
            recordMapper.updateById(patch);
            try {
                Map<String, Object> content = generator.generate(projectId, kind,
                        paramsOf(template.params), period.from(), period.to());
                patch = new ReportRecordEntity();
                patch.id = record.id;
                patch.status = "SUCCEEDED";
                patch.content = content;
                patch.generatedAt = OffsetDateTime.now(ZoneOffset.UTC);
                recordMapper.updateById(patch);
                progress.report(1.0D);
                return Map.of("reportId", record.id);
            } catch (RuntimeException ex) {
                log.error("报表生成失败 reportId={}", record.id, ex);
                patch = new ReportRecordEntity();
                patch.id = record.id;
                patch.status = "FAILED";
                patch.error = ex.getMessage() == null ? "生成失败" : truncate(ex.getMessage());
                patch.generatedAt = OffsetDateTime.now(ZoneOffset.UTC);
                recordMapper.updateById(patch);
                throw ex;
            }
        });
        auditTrail.record("rpt:report:generate", "report/" + record.id,
                Map.of("templateId", template.id, "kind", kind.name()));
        return new GenerateResponse(Long.toString(record.id), Long.toString(taskId));
    }

    /** 定时生成：同一模板同一周期只生成一次。 */
    public void generateScheduled(ReportTemplateEntity template, LocalDate from, LocalDate to) {
        Long existing = recordMapper.selectCount(new QueryWrapper<ReportRecordEntity>()
                .eq("template_id", template.id)
                .eq("period_start", from)
                .eq("period_end", to));
        if (existing != null && existing > 0) {
            return;
        }
        generate(template.projectId, template.createdBy == null ? 0L : template.createdBy,
                Long.toString(template.id), from, to);
    }

    public PageResult<ReportSummary> listReports(long projectId, String kind, int page, int size) {
        QueryWrapper<ReportRecordEntity> query = new QueryWrapper<ReportRecordEntity>()
                .eq("project_id", projectId)
                .orderByDesc("created_at");
        if (kind != null && !kind.isBlank()) {
            query.eq("kind", ReportKind.parse(kind).name());
        }
        Page<ReportRecordEntity> result = recordMapper.selectPage(new Page<>(normalizePage(page),
                normalizeSize(size)), query);
        return new PageResult<>(result.getRecords().stream().map(ReportService::toSummary).toList(),
                result.getTotal(), normalizePage(page), normalizeSize(size));
    }

    public ReportResponse getReport(long projectId, long id) {
        ReportRecordEntity record = requireRecord(projectId, id);
        if (!"SUCCEEDED".equals(record.status)) {
            throw new BizException(ReportErrorCode.REPORT_NOT_READY, "报表尚未生成完成");
        }
        return new ReportResponse(record.id, record.name, record.kind, record.periodStart, record.periodEnd,
                record.status, record.error, record.generatedAt, contentOf(record.content));
    }

    /** 导出报表：XLSX / PDF。 */
    public ExportedReport export(long projectId, long id, String format) {
        ReportRecordEntity record = requireRecord(projectId, id);
        if (!"SUCCEEDED".equals(record.status)) {
            throw new BizException(ReportErrorCode.REPORT_NOT_READY, "报表尚未生成完成");
        }
        Map<String, Object> content = contentOf(record.content);
        String normalized = format == null ? "XLSX" : format.trim().toUpperCase();
        String baseName = (record.name == null ? "report" : record.name).replaceAll("[\\\\/:*?\"<>|]", "-");
        if ("XLSX".equals(normalized)) {
            return new ExportedReport(exporter.excel(content), "application/vnd.openxmlformats-officedocument."
                    + "spreadsheetml.sheet", baseName + ".xlsx");
        }
        if ("PDF".equals(normalized)) {
            return new ExportedReport(exporter.pdf(content), "application/pdf", baseName + ".pdf");
        }
        throw new BizException(ReportErrorCode.EXPORT_FORMAT_INVALID, "只支持 XLSX 或 PDF 导出");
    }

    public List<ReportTemplateEntity> enabledTemplates() {
        return templateMapper.selectList(new QueryWrapper<ReportTemplateEntity>()
                .eq("enabled", true).eq("deleted", false)
                .isNotNull("cron_expr").ne("cron_expr", ""));
    }

    private ReportTemplateEntity requireTemplate(long projectId, long id) {
        ReportTemplateEntity entity = templateMapper.selectOne(new QueryWrapper<ReportTemplateEntity>()
                .eq("id", id).eq("project_id", projectId).eq("deleted", false));
        if (entity == null) {
            throw new BizException(ReportErrorCode.TEMPLATE_NOT_FOUND, "报表模板不存在");
        }
        return entity;
    }

    private ReportRecordEntity requireRecord(long projectId, long id) {
        ReportRecordEntity entity = recordMapper.selectOne(new QueryWrapper<ReportRecordEntity>()
                .eq("id", id).eq("project_id", projectId));
        if (entity == null) {
            throw new BizException(ReportErrorCode.REPORT_NOT_FOUND, "报表不存在");
        }
        return entity;
    }

    private static void applyTemplate(ReportTemplateEntity entity, TemplateRequest request) {
        ReportKind kind = ReportKind.parse(request.kind());
        entity.name = request.name() == null ? kind.label() : request.name().trim();
        entity.kind = kind.name();
        entity.enabled = request.enabled() == null || request.enabled();
        entity.cronExpr = validateCron(request.cronExpr());
        entity.params = request.params() == null ? new LinkedHashMap<String, Object>() : request.params();
    }

    private static String validateCron(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            CronExpression.parse(raw.trim());
        } catch (IllegalArgumentException ex) {
            throw new BizException(ReportErrorCode.TEMPLATE_INVALID, "cronExpr 不合法：" + raw);
        }
        return raw.trim();
    }

    private static TemplateResponse toTemplate(ReportTemplateEntity entity) {
        return new TemplateResponse(entity.id, entity.name, entity.kind, entity.cronExpr,
                Boolean.TRUE.equals(entity.enabled), paramsOf(entity.params),
                entity.version == null ? 0 : entity.version);
    }

    private static ReportSummary toSummary(ReportRecordEntity entity) {
        return new ReportSummary(entity.id, entity.name, entity.kind, entity.periodStart, entity.periodEnd,
                entity.status, entity.error, entity.generatedAt);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> paramsOf(Object raw) {
        return raw instanceof Map<?, ?> map ? (Map<String, Object>) map : Map.of();
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> contentOf(Object raw) {
        return raw instanceof Map<?, ?> map ? (Map<String, Object>) map : Map.of();
    }

    private static long requireId(String raw, String field) {
        try {
            return Long.parseLong(raw == null ? "" : raw.trim());
        } catch (NumberFormatException ex) {
            throw new BizException(ReportErrorCode.REPORT_INVALID, field + " 不是合法的 ID");
        }
    }

    private static int normalizePage(int page) {
        return Math.max(1, page);
    }

    private static int normalizeSize(int size) {
        return Math.min(200, Math.max(1, size));
    }

    private static String truncate(String message) {
        return message.length() > 500 ? message.substring(0, 500) : message;
    }

    /** 导出结果（文件名用于 Content-Disposition）。 */
    public record ExportedReport(byte[] bytes, String contentType, String fileName) {
    }
}
