package com.bms.platform.realtime.web;

import com.bms.platform.realtime.api.RealtimePermissionCodes;
import com.bms.platform.realtime.app.RealtimeAccessGuard;
import com.bms.platform.realtime.app.RealtimeValueService;
import com.bms.platform.realtime.web.dto.PointValueResponse;
import com.bms.platform.realtime.web.dto.RealtimeValuesRequest;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 实时值（M05）：POST /rt/values。
 */
@RestController
@RequestMapping("/api/v1/rt")
public class RealtimeController {

    private final RealtimeAccessGuard accessGuard;

    private final RealtimeValueService valueService;

    public RealtimeController(RealtimeAccessGuard accessGuard, RealtimeValueService valueService) {
        this.accessGuard = accessGuard;
        this.valueService = valueService;
    }

    @PostMapping("/values")
    @PreAuthorize("hasAuthority('" + RealtimePermissionCodes.VALUE_READ + "')")
    public List<PointValueResponse> values(@Valid @RequestBody RealtimeValuesRequest request) {
        long projectId = accessGuard.requireProject();
        List<Long> pointIds = RealtimeIds.parse(request.pointIds(), "pointIds");
        return valueService.read(projectId, pointIds).stream()
                .map(value -> new PointValueResponse(Long.toString(value.pointId()), value.tsMillis(),
                        value.value(), value.quality()))
                .toList();
    }
}
