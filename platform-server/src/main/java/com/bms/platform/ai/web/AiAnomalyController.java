package com.bms.platform.ai.web;

import com.bms.platform.ai.api.AiPermissionCodes;
import com.bms.platform.ai.app.AiAnomalyService;
import com.bms.platform.ai.web.dto.AiDtos.Anomaly;
import com.bms.platform.ai.web.dto.AiDtos.AnomalyInput;
import com.bms.platform.ai.web.dto.AiDtos.FeedbackRequest;
import com.bms.platform.iam.api.DataScopeService;
import com.bms.platform.shared.error.BizException;
import com.bms.platform.shared.error.CommonErrorCode;
import com.bms.platform.shared.tenant.TenantContext;
import com.bms.platform.shared.web.PageResult;
import jakarta.validation.Valid;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** AI 能耗异常接口（M13 T63）。 */
@RestController
@RequestMapping("/api/v1")
public class AiAnomalyController {

    private final AiAnomalyService anomalyService;

    private final DataScopeService dataScopeService;

    public AiAnomalyController(AiAnomalyService anomalyService, DataScopeService dataScopeService) {
        this.anomalyService = anomalyService;
        this.dataScopeService = dataScopeService;
    }

    @GetMapping("/ai/anomalies")
    @PreAuthorize("hasAuthority('" + AiPermissionCodes.ANOMALY_READ + "')")
    public PageResult<Anomaly> anomalies(@RequestParam(required = false) String meterId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
            OffsetDateTime from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
            OffsetDateTime to,
            @RequestParam(required = false) String feedback,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        return anomalyService.list(requireProject(), meterId, from, to, feedback, page, size);
    }

    @PostMapping("/ai/anomalies/{id}:feedback")
    @PreAuthorize("hasAuthority('" + AiPermissionCodes.ANOMALY_FEEDBACK + "')")
    public Anomaly feedback(@PathVariable long id, @Valid @RequestBody FeedbackRequest request) {
        long projectId = requireProject();
        return anomalyService.feedback(projectId, currentUserId(), id, request);
    }

    /** 供 analytics-service 服务账号写入检测结果。 */
    @PostMapping("/internal/ai/anomalies")
    @PreAuthorize("hasAuthority('" + AiPermissionCodes.ANOMALY_WRITE + "')")
    public ResponseEntity<Map<String, Integer>> write(
            @Valid @RequestBody List<AnomalyInput> inputs) {
        int written = anomalyService.write(requireProject(), inputs);
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of("written", written));
    }

    private long requireProject() {
        long projectId = TenantContext.requireProjectId();
        if (!dataScopeService.canAccessProject(currentUserId(), projectId)) {
            throw new BizException(CommonErrorCode.FORBIDDEN, "无权访问该项目");
        }
        return projectId;
    }

    private long currentUserId() {
        return TenantContext.current().map(TenantContext.Tenant::userId)
                .orElseThrow(() -> new BizException(CommonErrorCode.UNAUTHORIZED, "未登录"));
    }
}
