package com.bms.platform.energy.web;

import com.bms.platform.energy.api.EnergyPermissionCodes;
import com.bms.platform.energy.app.EnergyAccessGuard;
import com.bms.platform.energy.app.EnergyTariffService;
import com.bms.platform.energy.web.dto.EnergyDtos;
import com.bms.platform.shared.error.BizException;
import jakarta.validation.Valid;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 能耗费率与月度账单（M08）。
 */
@RestController
@RequestMapping("/api/v1")
public class EnergyTariffController {

    private final EnergyAccessGuard accessGuard;

    private final EnergyTariffService tariffService;

    public EnergyTariffController(EnergyAccessGuard accessGuard, EnergyTariffService tariffService) {
        this.accessGuard = accessGuard;
        this.tariffService = tariffService;
    }

    @GetMapping("/tariffs")
    @PreAuthorize("hasAuthority('" + EnergyPermissionCodes.TARIFF_READ + "')")
    public List<EnergyDtos.TariffResponse> tariffs(@RequestParam(required = false) String energyType) {
        long projectId = accessGuard.requireProject();
        return tariffService.list(projectId, energyType).stream()
                .map(EnergyTariffController::toResponse).toList();
    }

    @PostMapping("/tariffs")
    @PreAuthorize("hasAuthority('" + EnergyPermissionCodes.TARIFF_WRITE + "')")
    public ResponseEntity<EnergyDtos.TariffResponse> create(
            @Valid @RequestBody EnergyDtos.TariffRequest request) {
        long projectId = accessGuard.requireProject();
        var view = tariffService.create(projectId, accessGuard.currentUserId(), toCommand(request));
        return ResponseEntity.status(HttpStatus.CREATED).body(toResponse(view));
    }

    @PutMapping("/tariffs/{id}")
    @PreAuthorize("hasAuthority('" + EnergyPermissionCodes.TARIFF_WRITE + "')")
    public EnergyDtos.TariffResponse update(@PathVariable String id,
            @Valid @RequestBody EnergyDtos.TariffRequest request) {
        long projectId = accessGuard.requireProject();
        return toResponse(tariffService.update(projectId, accessGuard.currentUserId(),
                EnergyWebMapper.requireId(id, "id"), toCommand(request)));
    }

    /** 月度账单：month 形如 2026-12。 */
    @GetMapping("/bills")
    @PreAuthorize("hasAuthority('" + EnergyPermissionCodes.TARIFF_READ + "')")
    public EnergyDtos.BillResponse bill(@RequestParam String month) {
        long projectId = accessGuard.requireProject();
        YearMonth parsed;
        try {
            parsed = YearMonth.parse(month);
        } catch (DateTimeParseException ex) {
            throw BizException.invalidArgument("月份格式应为 YYYY-MM");
        }
        var view = tariffService.bill(projectId, parsed);
        return new EnergyDtos.BillResponse(view.month(),
                view.rows().stream()
                        .map(row -> new EnergyDtos.BillRowResponse(String.valueOf(row.meterId()),
                                row.code(), row.name(), row.energyType(), row.unit(), row.usage(),
                                row.price(), row.amount()))
                        .toList(),
                view.totals().stream()
                        .map(total -> new EnergyDtos.BillTotalResponse(total.energyType(), total.unit(),
                                total.usage(), total.amount()))
                        .toList(),
                view.missingTariffMeters());
    }

    private static EnergyTariffService.TariffCommand toCommand(EnergyDtos.TariffRequest request) {
        return new EnergyTariffService.TariffCommand(request.energyType(), request.price(),
                request.currency(), request.effectiveFrom(), request.effectiveTo(), request.note());
    }

    private static EnergyDtos.TariffResponse toResponse(EnergyTariffService.TariffView view) {
        return new EnergyDtos.TariffResponse(String.valueOf(view.id()), view.energyType(), view.price(),
                view.currency(), view.effectiveFrom(), view.effectiveTo(), view.note(),
                view.createdBy() == null ? null : String.valueOf(view.createdBy()));
    }
}
