package com.bms.platform.energy.web;

import com.bms.platform.energy.api.EnergyPermissionCodes;
import com.bms.platform.energy.app.EnergyAccessGuard;
import com.bms.platform.energy.app.EnergyAdjustService;
import com.bms.platform.energy.app.EnergyBalanceService;
import com.bms.platform.energy.app.EnergyKpiService;
import com.bms.platform.energy.app.EnergyQueryService;
import com.bms.platform.energy.app.EnergyRecalcService;
import com.bms.platform.energy.app.EnergySettlementService;
import com.bms.platform.energy.web.dto.EnergyDtos;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.List;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 能耗查询、指标、总分表平衡与人工修正（M08 T42，api-design.md 的 /energy/* 接口）。
 */
@RestController
@RequestMapping("/api/v1")
public class EnergyQueryController {

    private final EnergyAccessGuard accessGuard;

    private final EnergyQueryService queryService;

    private final EnergyKpiService kpiService;

    private final EnergyBalanceService balanceService;

    private final EnergySettlementService settlementService;

    private final EnergyAdjustService adjustService;

    private final EnergyRecalcService recalcService;

    public EnergyQueryController(EnergyAccessGuard accessGuard, EnergyQueryService queryService,
            EnergyKpiService kpiService, EnergyBalanceService balanceService,
            EnergySettlementService settlementService, EnergyAdjustService adjustService,
            EnergyRecalcService recalcService) {
        this.accessGuard = accessGuard;
        this.queryService = queryService;
        this.kpiService = kpiService;
        this.balanceService = balanceService;
        this.settlementService = settlementService;
        this.adjustService = adjustService;
        this.recalcService = recalcService;
    }

    /** 能耗查询：维度、能源类型、时间粒度、同比/环比。 */
    @PostMapping("/energy/query")
    @PreAuthorize("hasAuthority('" + EnergyPermissionCodes.SUMMARY_READ + "')")
    public EnergyDtos.EnergyQueryResponse query(
            @Valid @RequestBody EnergyDtos.EnergyQueryRequest request) {
        long projectId = accessGuard.requireProject();
        return EnergyWebMapper.toResponse(
                queryService.query(projectId, EnergyWebMapper.toCommand(request)));
    }

    /** 单表日结算：带质量与溯源。 */
    @GetMapping("/energy/settlements")
    @PreAuthorize("hasAuthority('" + EnergyPermissionCodes.SETTLEMENT_READ + "')")
    public EnergyDtos.SettlementPageResponse settlements(
            @RequestParam(required = false) String meterId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String quality,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        long projectId = accessGuard.requireProject();
        return EnergyWebMapper.toResponse(settlementService.page(projectId,
                EnergyWebMapper.id(meterId, "meterId"), from, to, quality, page, size));
    }

    /** 人工修正日结算：必须填写原因，修正后触发维度汇总重算。 */
    @PostMapping("/energy/settlements/{id}:adjust")
    @PreAuthorize("hasAuthority('" + EnergyPermissionCodes.SETTLEMENT_ADJUST + "')")
    public EnergyDtos.SettlementResponse adjust(@PathVariable String id,
            @Valid @RequestBody EnergyDtos.SettlementAdjustRequest request) {
        long projectId = accessGuard.requireProject();
        return EnergyWebMapper.toResponse(adjustService.adjust(projectId,
                EnergyWebMapper.requireId(id, "id"), request.usage(), request.reason(),
                accessGuard.currentUserId()));
    }

    /** 触发指定范围重算：写入重算队列，由调度异步执行。 */
    @PostMapping("/energy/recalc")
    @PreAuthorize("hasAuthority('" + EnergyPermissionCodes.SUMMARY_RECALC + "')")
    public ResponseEntity<EnergyDtos.AsyncTaskRef> recalc(
            @Valid @RequestBody EnergyDtos.RecalcRequest request) {
        long projectId = accessGuard.requireProject();
        List<Long> meterIds = request.meterIds() == null ? List.of()
                : request.meterIds().stream()
                        .map(value -> EnergyWebMapper.requireId(value, "meterId")).toList();
        long taskId = recalcService.recalculate(projectId, accessGuard.currentUserId(), meterIds,
                request.from(), request.to());
        return ResponseEntity.accepted().body(new EnergyDtos.AsyncTaskRef(Long.toString(taskId)));
    }

    /** 总分表平衡：损耗率超过阈值或为负数时标记异常。 */
    @GetMapping("/energy/balance")
    @PreAuthorize("hasAuthority('" + EnergyPermissionCodes.SUMMARY_READ + "')")
    public EnergyDtos.BalanceResponse balance(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String energyType) {
        long projectId = accessGuard.requireProject();
        return EnergyWebMapper.toResponse(balanceService.balance(projectId, from, to, energyType));
    }

    /** 指标：EUI、单位面积碳排放、同比 / 环比。 */
    @GetMapping("/energy/kpi")
    @PreAuthorize("hasAuthority('" + EnergyPermissionCodes.SUMMARY_READ + "')")
    public EnergyDtos.KpiResponse kpi(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        long projectId = accessGuard.requireProject();
        return EnergyWebMapper.toResponse(kpiService.kpi(projectId, from, to));
    }
}
