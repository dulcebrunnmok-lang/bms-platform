package com.bms.platform.strategy.web;

import com.bms.platform.strategy.api.StrategyPermissionCodes;
import com.bms.platform.strategy.app.CalendarService;
import com.bms.platform.strategy.app.StrategyAccessGuard;
import com.bms.platform.strategy.web.dto.StrategyDtos.CalendarRequest;
import com.bms.platform.strategy.web.dto.StrategyDtos.CalendarResponse;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 节假日日历接口（M09）。
 */
@RestController
@RequestMapping("/api/v1/calendars")
public class CalendarController {

    private final CalendarService calendarService;

    private final StrategyAccessGuard accessGuard;

    public CalendarController(CalendarService calendarService, StrategyAccessGuard accessGuard) {
        this.calendarService = calendarService;
        this.accessGuard = accessGuard;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('" + StrategyPermissionCodes.CALENDAR_READ + "')")
    public List<CalendarResponse> list() {
        return calendarService.list(accessGuard.requireProject());
    }

    @PostMapping
    @PreAuthorize("hasAuthority('" + StrategyPermissionCodes.CALENDAR_WRITE + "')")
    public ResponseEntity<CalendarResponse> create(@Valid @RequestBody CalendarRequest request) {
        CalendarResponse response = calendarService.create(accessGuard.requireProject(),
                accessGuard.currentUserId(), request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('" + StrategyPermissionCodes.CALENDAR_WRITE + "')")
    public CalendarResponse update(@PathVariable long id,
            @Valid @RequestBody CalendarRequest request) {
        return calendarService.update(accessGuard.requireProject(), accessGuard.currentUserId(), id,
                request);
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('" + StrategyPermissionCodes.CALENDAR_WRITE + "')")
    public ResponseEntity<Void> delete(@PathVariable long id) {
        calendarService.delete(accessGuard.requireProject(), accessGuard.currentUserId(), id);
        return ResponseEntity.noContent().build();
    }
}
