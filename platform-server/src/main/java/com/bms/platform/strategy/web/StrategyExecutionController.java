package com.bms.platform.strategy.web;

import com.bms.platform.shared.web.PageResult;
import com.bms.platform.strategy.api.StrategyPermissionCodes;
import com.bms.platform.strategy.app.StrategyAccessGuard;
import com.bms.platform.strategy.app.StrategyExecutionService;
import com.bms.platform.strategy.web.dto.StrategyDtos.ExecutionResponse;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 策略执行记录查询（M09）。
 */
@RestController
@RequestMapping("/api/v1/strategy-executions")
public class StrategyExecutionController {

    private final StrategyExecutionService executionService;

    private final StrategyAccessGuard accessGuard;

    public StrategyExecutionController(StrategyExecutionService executionService,
            StrategyAccessGuard accessGuard) {
        this.executionService = executionService;
        this.accessGuard = accessGuard;
    }

    @GetMapping
    @PreAuthorize("hasAnyAuthority('" + StrategyPermissionCodes.SCENE_READ + "','"
            + StrategyPermissionCodes.SCHEDULE_READ + "')")
    public PageResult<ExecutionResponse> list(@RequestParam(required = false) Long sceneId,
            @RequestParam(required = false) Long scheduleId,
            @RequestParam(defaultValue = "1") int page, @RequestParam(defaultValue = "20") int size) {
        return executionService.list(accessGuard.requireProject(), sceneId, scheduleId, page, size);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('" + StrategyPermissionCodes.SCENE_READ + "','"
            + StrategyPermissionCodes.SCHEDULE_READ + "')")
    public ExecutionResponse get(@PathVariable long id) {
        return executionService.require(accessGuard.requireProject(), id);
    }
}
