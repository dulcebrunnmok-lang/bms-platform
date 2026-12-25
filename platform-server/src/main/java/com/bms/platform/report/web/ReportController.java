package com.bms.platform.report.web;

import com.bms.platform.report.api.ReportPermissionCodes;
import com.bms.platform.report.app.ReportAccessGuard;
import com.bms.platform.report.app.ReportService;
import com.bms.platform.report.web.dto.ReportDtos.GenerateRequest;
import com.bms.platform.report.web.dto.ReportDtos.GenerateResponse;
import com.bms.platform.report.web.dto.ReportDtos.ReportResponse;
import com.bms.platform.report.web.dto.ReportDtos.ReportSummary;
import com.bms.platform.report.web.dto.ReportDtos.TemplateRequest;
import com.bms.platform.report.web.dto.ReportDtos.TemplateResponse;
import com.bms.platform.shared.web.PageResult;
import jakarta.validation.Valid;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 报表模板、生成与导出（M11 T61）。 */
@RestController
@RequestMapping("/api/v1")
public class ReportController {

    private final ReportService reportService;

    private final ReportAccessGuard accessGuard;

    public ReportController(ReportService reportService, ReportAccessGuard accessGuard) {
        this.reportService = reportService;
        this.accessGuard = accessGuard;
    }

    @GetMapping("/report-templates")
    @PreAuthorize("hasAuthority('" + ReportPermissionCodes.TEMPLATE_READ + "')")
    public List<TemplateResponse> templates() {
        return reportService.listTemplates(accessGuard.requireMemberProject());
    }

    @PostMapping("/report-templates")
    @PreAuthorize("hasAuthority('" + ReportPermissionCodes.TEMPLATE_WRITE + "')")
    public ResponseEntity<TemplateResponse> createTemplate(@Valid @RequestBody TemplateRequest request) {
        long projectId = accessGuard.requireMemberProject();
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(reportService.createTemplate(projectId, accessGuard.currentUserId(), request));
    }

    @PostMapping("/report-templates/builtin")
    @PreAuthorize("hasAuthority('" + ReportPermissionCodes.TEMPLATE_WRITE + "')")
    public List<TemplateResponse> initBuiltinTemplates() {
        long projectId = accessGuard.requireMemberProject();
        return reportService.ensureBuiltinTemplates(projectId, accessGuard.currentUserId());
    }

    @PutMapping("/report-templates/{id}")
    @PreAuthorize("hasAuthority('" + ReportPermissionCodes.TEMPLATE_WRITE + "')")
    public TemplateResponse updateTemplate(@PathVariable long id,
            @Valid @RequestBody TemplateRequest request) {
        long projectId = accessGuard.requireMemberProject();
        return reportService.updateTemplate(projectId, accessGuard.currentUserId(), id, request);
    }

    @DeleteMapping("/report-templates/{id}")
    @PreAuthorize("hasAuthority('" + ReportPermissionCodes.TEMPLATE_WRITE + "')")
    public ResponseEntity<Void> deleteTemplate(@PathVariable long id) {
        reportService.deleteTemplate(accessGuard.requireMemberProject(), accessGuard.currentUserId(), id);
        return ResponseEntity.noContent().build();
    }

    /** 异步生成报表，返回任务 ID 与报表 ID。 */
    @PostMapping("/reports:generate")
    @PreAuthorize("hasAuthority('" + ReportPermissionCodes.REPORT_GENERATE + "')")
    public ResponseEntity<GenerateResponse> generate(@Valid @RequestBody GenerateRequest request) {
        long projectId = accessGuard.requireMemberProject();
        GenerateResponse response = reportService.generate(projectId, accessGuard.currentUserId(),
                request.templateId(), request.periodStart(), request.periodEnd());
        return ResponseEntity.accepted().body(response);
    }

    @GetMapping("/reports")
    @PreAuthorize("hasAuthority('" + ReportPermissionCodes.REPORT_READ + "')")
    public PageResult<ReportSummary> reports(@RequestParam(required = false) String kind,
            @RequestParam(defaultValue = "1") int page, @RequestParam(defaultValue = "20") int size) {
        return reportService.listReports(accessGuard.requireMemberProject(), kind, page, size);
    }

    @GetMapping("/reports/{id}")
    @PreAuthorize("hasAuthority('" + ReportPermissionCodes.REPORT_READ + "')")
    public ReportResponse report(@PathVariable long id) {
        return reportService.getReport(accessGuard.requireMemberProject(), id);
    }

    /** 导出报表：format=XLSX（默认）或 PDF。 */
    @GetMapping("/reports/{id}/export")
    @PreAuthorize("hasAuthority('" + ReportPermissionCodes.REPORT_READ + "')")
    public ResponseEntity<byte[]> export(@PathVariable long id,
            @RequestParam(defaultValue = "XLSX") String format) {
        ReportService.ExportedReport report = reportService.export(
                accessGuard.requireMemberProject(), id, format);
        String encoded = URLEncoder.encode(report.fileName(), StandardCharsets.UTF_8)
                .replace("+", "%20");
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(report.contentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename*=UTF-8''" + encoded)
                .body(report.bytes());
    }
}
