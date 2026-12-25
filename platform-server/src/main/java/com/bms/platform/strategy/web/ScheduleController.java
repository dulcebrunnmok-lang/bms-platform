package com.bms.platform.strategy.web;

import com.bms.platform.shared.web.IdempotencyKeyFilter;
import com.bms.platform.shared.error.BizException;
import com.bms.platform.shared.error.CommonErrorCode;
import com.bms.platform.shared.web.PageResult;
import com.bms.platform.strategy.api.StrategyPermissionCodes;
import com.bms.platform.strategy.app.ScheduleService;
import com.bms.platform.strategy.app.StrategyAccessGuard;
import com.bms.platform.strategy.web.dto.StrategyDtos.OccurrenceResponse;
import com.bms.platform.strategy.web.dto.StrategyDtos.ScheduleRequest;
import com.bms.platform.strategy.web.dto.StrategyDtos.ScheduleResponse;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.List;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 日程接口（M09）。
 */
@RestController
@RequestMapping("/api/v1/schedules")
public class ScheduleController {

    private final ScheduleService scheduleService;

    private final StrategyAccessGuard accessGuard;

    public ScheduleController(ScheduleService scheduleService, StrategyAccessGuard accessGuard) {
        this.scheduleService = scheduleService;
        this.accessGuard = accessGuard;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('" + StrategyPermissionCodes.SCHEDULE_READ + "')")
    public PageResult<ScheduleResponse> list(@RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        return scheduleService.list(accessGuard.requireProject(), page, size);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('" + StrategyPermissionCodes.SCHEDULE_READ + "')")
    public ScheduleResponse get(@PathVariable long id) {
        return scheduleService.get(accessGuard.requireProject(), id);
    }

    @PostMapping
    @PreAuthorize("hasAuthority('" + StrategyPermissionCodes.SCHEDULE_WRITE + "')")
    public ResponseEntity<ScheduleResponse> create(
            @RequestHeader(value = IdempotencyKeyFilter.HEADER, required = false) String idempotencyKey,
            @Valid @RequestBody ScheduleRequest request) {
        requireIdempotencyKey(idempotencyKey);
        ScheduleResponse response = scheduleService.create(accessGuard.requireProject(),
                accessGuard.currentUserId(), request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('" + StrategyPermissionCodes.SCHEDULE_WRITE + "')")
    public ScheduleResponse update(@PathVariable long id,
            @Valid @RequestBody ScheduleRequest request) {
        return scheduleService.update(accessGuard.requireProject(), accessGuard.currentUserId(), id,
                request);
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('" + StrategyPermissionCodes.SCHEDULE_WRITE + "')")
    public ResponseEntity<Void> delete(@PathVariable long id) {
        scheduleService.delete(accessGuard.requireProject(), accessGuard.currentUserId(), id);
        return ResponseEntity.noContent().build();
    }

    /** 预览未来 7 天（含 from，缺省今天）。 */
    @GetMapping("/{id}/preview")
    @PreAuthorize("hasAuthority('" + StrategyPermissionCodes.SCHEDULE_READ + "')")
    public List<OccurrenceResponse> preview(@PathVariable long id,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from) {
        return scheduleService.preview(accessGuard.requireProject(), id, from);
    }

    private static void requireIdempotencyKey(String key) {
        if (key == null || key.isBlank()) {
            throw new BizException(CommonErrorCode.VALIDATION_FAILED, "缺少 Idempotency-Key 请求头");
        }
    }
}
