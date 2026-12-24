package com.bms.platform.alarm.web;

import com.bms.platform.alarm.api.AlarmPermissionCodes;
import com.bms.platform.alarm.app.AlarmAccessGuard;
import com.bms.platform.alarm.app.AlarmEventService;
import com.bms.platform.alarm.web.dto.AlarmDtos;
import com.bms.platform.shared.web.CursorSlice;
import jakarta.validation.Valid;
import java.time.Instant;
import java.util.List;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 告警事件（M07，contracts/openapi/alarm.yaml）：活动告警、历史、确认与关闭。
 */
@RestController
@RequestMapping("/api/v1/alarms")
public class AlarmEventController {

    private final AlarmAccessGuard accessGuard;

    private final AlarmEventService eventService;

    public AlarmEventController(AlarmAccessGuard accessGuard, AlarmEventService eventService) {
        this.accessGuard = accessGuard;
        this.eventService = eventService;
    }

    @GetMapping("/active")
    @PreAuthorize("hasAuthority('" + AlarmPermissionCodes.ALARM_READ + "')")
    public List<AlarmDtos.AlarmEventResponse> active(@RequestParam(required = false) Integer level,
            @RequestParam(required = false) String equipId,
            @RequestParam(required = false) String spaceId) {
        long projectId = accessGuard.requireProject();
        return eventService.active(projectId, accessGuard.currentUserId(), level,
                        AlarmIds.parseNullable(equipId, "equipId"),
                        AlarmIds.parseNullable(spaceId, "spaceId")).stream()
                .map(AlarmWebMapper::toResponse).toList();
    }

    @GetMapping
    @PreAuthorize("hasAuthority('" + AlarmPermissionCodes.ALARM_READ + "')")
    public AlarmDtos.AlarmHistoryPage history(@RequestParam(required = false) String cursor,
            @RequestParam(required = false) Integer size,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String pointId) {
        long projectId = accessGuard.requireProject();
        CursorSlice<com.bms.platform.alarm.app.view.AlarmEventView> slice = eventService.history(
                projectId, accessGuard.currentUserId(), cursor, size == null ? 20 : size, from, to,
                status, AlarmIds.parseNullable(pointId, "pointId"));
        return new AlarmDtos.AlarmHistoryPage(
                slice.items().stream().map(AlarmWebMapper::toResponse).toList(), slice.nextCursor());
    }

    @PostMapping("/{id}:ack")
    @PreAuthorize("hasAuthority('" + AlarmPermissionCodes.ALARM_HANDLE + "')")
    public AlarmDtos.AlarmEventResponse ack(@PathVariable String id,
            @RequestBody(required = false) @Valid AlarmDtos.AlarmHandleRequest request) {
        long projectId = accessGuard.requireProject();
        return AlarmWebMapper.toResponse(eventService.ack(projectId, accessGuard.currentUserId(),
                AlarmIds.require(id, "id"), request == null ? null : request.note()));
    }

    @PostMapping("/{id}:close")
    @PreAuthorize("hasAuthority('" + AlarmPermissionCodes.ALARM_HANDLE + "')")
    public AlarmDtos.AlarmEventResponse close(@PathVariable String id,
            @RequestBody(required = false) @Valid AlarmDtos.AlarmHandleRequest request) {
        long projectId = accessGuard.requireProject();
        return AlarmWebMapper.toResponse(eventService.close(projectId, accessGuard.currentUserId(),
                AlarmIds.require(id, "id"), request == null ? null : request.note()));
    }

    @PostMapping("/batch-ack")
    @PreAuthorize("hasAuthority('" + AlarmPermissionCodes.ALARM_HANDLE + "')")
    public AlarmDtos.BatchAckResponse batchAck(@Valid @RequestBody AlarmDtos.BatchAckRequest request) {
        long projectId = accessGuard.requireProject();
        List<Long> ids = request.ids().stream().map(id -> AlarmIds.require(id, "ids")).toList();
        var result = eventService.batchAck(projectId, accessGuard.currentUserId(), ids, request.note());
        return new AlarmDtos.BatchAckResponse(result.succeeded(), result.failed());
    }
}
