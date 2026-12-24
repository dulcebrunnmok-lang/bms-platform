package com.bms.platform.realtime.web;

import com.bms.platform.realtime.api.RealtimePermissionCodes;
import com.bms.platform.realtime.app.RealtimeAccessGuard;
import com.bms.platform.realtime.app.RealtimeQueryService;
import com.bms.platform.realtime.app.TimeSeriesQueryCommand;
import com.bms.platform.realtime.app.view.PointSeriesView;
import com.bms.platform.realtime.app.view.TimeSeriesResultView;
import com.bms.platform.realtime.web.dto.AsyncTaskRefResponse;
import com.bms.platform.realtime.web.dto.SeriesPointResponse;
import com.bms.platform.realtime.web.dto.TimeSeriesQueryRequest;
import com.bms.platform.realtime.web.dto.TimeSeriesQueryResponse;
import com.bms.platform.realtime.web.dto.TimeSeriesSeriesResponse;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 历史查询（M05）：POST /ts/query、POST /ts/export。
 */
@RestController
@RequestMapping("/api/v1/ts")
public class TimeSeriesController {

    private final RealtimeAccessGuard accessGuard;

    private final RealtimeQueryService queryService;

    public TimeSeriesController(RealtimeAccessGuard accessGuard, RealtimeQueryService queryService) {
        this.accessGuard = accessGuard;
        this.queryService = queryService;
    }

    @PostMapping("/query")
    @PreAuthorize("hasAuthority('" + RealtimePermissionCodes.VALUE_READ + "')")
    public TimeSeriesQueryResponse query(@Valid @RequestBody TimeSeriesQueryRequest request) {
        long projectId = accessGuard.requireProject();
        TimeSeriesResultView result = queryService.query(projectId,
                RealtimeIds.parse(request.pointIds(), "pointIds"), toCommand(request));
        return new TimeSeriesQueryResponse(result.resolution(),
                result.series().stream().map(TimeSeriesController::toResponse).toList());
    }

    @PostMapping("/export")
    @PreAuthorize("hasAuthority('" + RealtimePermissionCodes.VALUE_READ + "')")
    public ResponseEntity<AsyncTaskRefResponse> export(@Valid @RequestBody TimeSeriesQueryRequest request) {
        long projectId = accessGuard.requireProject();
        long taskId = queryService.export(projectId,
                RealtimeIds.parse(request.pointIds(), "pointIds"), toCommand(request));
        return ResponseEntity.status(HttpStatus.ACCEPTED)
                .body(new AsyncTaskRefResponse(Long.toString(taskId)));
    }

    private static TimeSeriesQueryCommand toCommand(TimeSeriesQueryRequest request) {
        return TimeSeriesQueryCommand.of(request.from(), request.to(), request.resolution(), request.agg(),
                request.maxPoints());
    }

    private static TimeSeriesSeriesResponse toResponse(PointSeriesView series) {
        List<SeriesPointResponse> data = series.data().stream()
                .map(point -> new SeriesPointResponse(point.tsMillis(), point.value(), point.quality()))
                .toList();
        return new TimeSeriesSeriesResponse(Long.toString(series.pointId()), series.unit(), data);
    }
}
