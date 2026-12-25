package com.bms.platform.ops.web;

import com.bms.platform.iam.api.DataScopeService;
import com.bms.platform.ops.api.OpsPermissionCodes;
import com.bms.platform.ops.app.OpsGatewayService;
import com.bms.platform.ops.app.OpsHealthService;
import com.bms.platform.ops.app.OpsQualityService;
import com.bms.platform.shared.asynctask.AsyncTaskService;
import com.bms.platform.shared.asynctask.AsyncTaskView;
import com.bms.platform.shared.error.BizException;
import com.bms.platform.shared.error.CommonErrorCode;
import com.bms.platform.shared.tenant.TenantContext;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import org.springframework.core.io.ClassPathResource;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 运维接口（M12 T62）：网关状态、采集质量、服务健康、Grafana 看板与异步任务查询。 */
@RestController
@RequestMapping("/api/v1")
public class OpsController {

    private final OpsGatewayService gatewayService;

    private final OpsQualityService qualityService;

    private final OpsHealthService healthService;

    private final AsyncTaskService asyncTaskService;

    private final DataScopeService dataScopeService;

    private final ObjectMapper objectMapper;

    public OpsController(OpsGatewayService gatewayService, OpsQualityService qualityService,
            OpsHealthService healthService, AsyncTaskService asyncTaskService,
            DataScopeService dataScopeService, ObjectMapper objectMapper) {
        this.gatewayService = gatewayService;
        this.qualityService = qualityService;
        this.healthService = healthService;
        this.asyncTaskService = asyncTaskService;
        this.dataScopeService = dataScopeService;
        this.objectMapper = objectMapper;
    }

    @GetMapping("/ops/gateways")
    @PreAuthorize("hasAuthority('" + OpsPermissionCodes.GATEWAY_READ + "')")
    public List<OpsGatewayService.GatewayStatus> gateways(
            @RequestParam(required = false) Boolean online) {
        return gatewayService.list(requireProject(), online);
    }

    @GetMapping("/ops/data-quality")
    @PreAuthorize("hasAuthority('" + OpsPermissionCodes.QUALITY_READ + "')")
    public OpsQualityService.DataQuality dataQuality(
            @RequestParam(required = false) String gatewayId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime to) {
        if (from.isAfter(to)) {
            throw new BizException(CommonErrorCode.VALIDATION_FAILED, "from 不能晚于 to");
        }
        Long parsedGatewayId = gatewayId == null || gatewayId.isBlank() ? null
                : parseId(gatewayId, "gatewayId");
        return qualityService.quality(requireProject(), parsedGatewayId);
    }

    @GetMapping("/ops/health")
    @PreAuthorize("hasAuthority('" + OpsPermissionCodes.HEALTH_READ + "')")
    public List<OpsHealthService.ServiceHealth> health() {
        requireProject();
        return healthService.health();
    }

    /** Grafana 看板 JSON（运维页面提供下载）。 */
    @GetMapping("/ops/grafana-dashboard")
    @PreAuthorize("hasAuthority('" + OpsPermissionCodes.HEALTH_READ + "')")
    public ResponseEntity<Map<String, Object>> grafanaDashboard() throws IOException {
        requireProject();
        ClassPathResource resource = new ClassPathResource("grafana/bms-overview.json");
        try (InputStream input = resource.getInputStream()) {
            @SuppressWarnings("unchecked")
            Map<String, Object> dashboard = objectMapper.readValue(input, Map.class);
            return ResponseEntity.ok(dashboard);
        }
    }

    @GetMapping("/tasks/{taskId}")
    @PreAuthorize("hasAuthority('" + OpsPermissionCodes.HEALTH_READ + "')")
    public TaskStatus task(@PathVariable String taskId) {
        long projectId = requireProject();
        AsyncTaskView view = asyncTaskService.find(projectId, parseId(taskId, "taskId"))
                .orElseThrow(() -> new BizException(CommonErrorCode.NOT_FOUND, "任务不存在"));
        return new TaskStatus(Long.toString(view.taskId()), view.status().name(), view.progress(),
                view.result(), view.error());
    }

    private long requireProject() {
        long projectId = TenantContext.requireProjectId();
        long userId = TenantContext.current().map(TenantContext.Tenant::userId)
                .orElseThrow(() -> new BizException(CommonErrorCode.UNAUTHORIZED, "未登录"));
        if (!dataScopeService.canAccessProject(userId, projectId)) {
            throw new BizException(CommonErrorCode.FORBIDDEN, "无权访问该项目");
        }
        return projectId;
    }

    private static long parseId(String raw, String field) {
        try {
            return Long.parseLong(raw.trim());
        } catch (NumberFormatException ex) {
            throw new BizException(CommonErrorCode.VALIDATION_FAILED, field + " 不是合法的 ID");
        }
    }

    /** GET /tasks/{taskId} 响应（common.yaml TaskStatus）。 */
    public record TaskStatus(String taskId, String status, Double progress,
            Map<String, Object> result, String error) {
    }
}
