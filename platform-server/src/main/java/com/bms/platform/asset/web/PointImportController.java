package com.bms.platform.asset.web;

import com.bms.platform.asset.api.AssetPermissionCodes;
import com.bms.platform.asset.app.AssetAccessGuard;
import com.bms.platform.asset.app.PointExcelService;
import com.bms.platform.asset.app.PointImportService;
import com.bms.platform.asset.app.PointService;
import com.bms.platform.asset.app.view.ImportReportView;
import com.bms.platform.asset.web.dto.AsyncTaskRefResponse;
import com.bms.platform.asset.web.dto.CommitImportRequest;
import com.bms.platform.asset.web.dto.ImportReportResponse;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * 点位批量导入导出（T15）：两阶段导入、Excel 导出（空数据导出即导入模板）。
 */
@RestController
@RequestMapping("/api/v1")
public class PointImportController {

    private static final MediaType XLSX =
            MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

    private final PointImportService importService;

    private final PointExcelService excelService;

    private final PointService pointService;

    private final AssetAccessGuard accessGuard;

    private final AssetWebMapper mapper;

    public PointImportController(PointImportService importService, PointExcelService excelService,
            PointService pointService, AssetAccessGuard accessGuard, AssetWebMapper mapper) {
        this.importService = importService;
        this.excelService = excelService;
        this.pointService = pointService;
        this.accessGuard = accessGuard;
        this.mapper = mapper;
    }

    @PostMapping("/points:batch-import")
    @PreAuthorize("hasAuthority('" + AssetPermissionCodes.POINT_WRITE + "')")
    public ImportReportResponse validate(@RequestPart("file") MultipartFile file) {
        long projectId = accessGuard.requireProject();
        ImportReportView view = importService.validate(projectId, file);
        List<ImportReportResponse.ImportErrorResponse> errors = view.errors().stream()
                .map(mapper::toResponse)
                .toList();
        return new ImportReportResponse(view.importToken(), view.total(), view.validCount(), view.invalidCount(),
                errors);
    }

    @PostMapping("/points:batch-import-commit")
    @PreAuthorize("hasAuthority('" + AssetPermissionCodes.POINT_WRITE + "')")
    public ResponseEntity<AsyncTaskRefResponse> commit(@Valid @RequestBody CommitImportRequest request) {
        long projectId = accessGuard.requireProject();
        String taskId = importService.commit(projectId, request.importToken());
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(new AsyncTaskRefResponse(taskId));
    }

    @GetMapping("/points:export")
    @PreAuthorize("hasAuthority('" + AssetPermissionCodes.POINT_READ + "')")
    public void export(@RequestParam(required = false) String gatewayId,
            @RequestParam(required = false) String spaceId, HttpServletResponse response) throws IOException {
        long projectId = accessGuard.requireProject();
        response.setContentType(XLSX.toString());
        response.setHeader(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                .filename("points.xlsx", StandardCharsets.UTF_8)
                .build()
                .toString());
        excelService.export(pointService.exportPoints(projectId,
                AssetIds.parseNullable(gatewayId, "gatewayId"),
                AssetIds.parseNullable(spaceId, "spaceId")), response.getOutputStream());
    }
}
