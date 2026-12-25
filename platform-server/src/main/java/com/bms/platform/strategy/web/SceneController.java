package com.bms.platform.strategy.web;

import com.bms.platform.shared.web.IdempotencyKeyFilter;
import com.bms.platform.shared.error.BizException;
import com.bms.platform.shared.error.CommonErrorCode;
import com.bms.platform.shared.web.PageResult;
import com.bms.platform.strategy.api.StrategyPermissionCodes;
import com.bms.platform.strategy.app.SceneService;
import com.bms.platform.strategy.app.StrategyAccessGuard;
import com.bms.platform.strategy.web.dto.StrategyDtos.ExecuteResponse;
import com.bms.platform.strategy.web.dto.StrategyDtos.SceneRequest;
import com.bms.platform.strategy.web.dto.StrategyDtos.SceneResponse;
import jakarta.validation.Valid;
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
 * 场景接口（M09）。
 */
@RestController
@RequestMapping("/api/v1/scenes")
public class SceneController {

    private final SceneService sceneService;

    private final StrategyAccessGuard accessGuard;

    public SceneController(SceneService sceneService, StrategyAccessGuard accessGuard) {
        this.sceneService = sceneService;
        this.accessGuard = accessGuard;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('" + StrategyPermissionCodes.SCENE_READ + "')")
    public PageResult<SceneResponse> list(@RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        return sceneService.list(accessGuard.requireProject(), page, size);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('" + StrategyPermissionCodes.SCENE_READ + "')")
    public SceneResponse get(@PathVariable long id) {
        return sceneService.get(accessGuard.requireProject(), id);
    }

    @PostMapping
    @PreAuthorize("hasAuthority('" + StrategyPermissionCodes.SCENE_WRITE + "')")
    public ResponseEntity<SceneResponse> create(
            @RequestHeader(value = IdempotencyKeyFilter.HEADER, required = false) String idempotencyKey,
            @Valid @RequestBody SceneRequest request) {
        requireIdempotencyKey(idempotencyKey);
        SceneResponse response = sceneService.create(accessGuard.requireProject(),
                accessGuard.currentUserId(), request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('" + StrategyPermissionCodes.SCENE_WRITE + "')")
    public SceneResponse update(@PathVariable long id, @Valid @RequestBody SceneRequest request) {
        return sceneService.update(accessGuard.requireProject(), accessGuard.currentUserId(), id,
                request);
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('" + StrategyPermissionCodes.SCENE_WRITE + "')")
    public ResponseEntity<Void> delete(@PathVariable long id) {
        sceneService.delete(accessGuard.requireProject(), accessGuard.currentUserId(), id);
        return ResponseEntity.noContent().build();
    }

    /** 执行场景（异步），返回执行记录 ID。 */
    @PostMapping("/{id}:execute")
    @PreAuthorize("hasAuthority('" + StrategyPermissionCodes.SCENE_EXECUTE + "')")
    public ResponseEntity<ExecuteResponse> execute(
            @RequestHeader(value = IdempotencyKeyFilter.HEADER, required = false) String idempotencyKey,
            @PathVariable long id) {
        requireIdempotencyKey(idempotencyKey);
        return ResponseEntity.status(HttpStatus.ACCEPTED)
                .body(sceneService.execute(accessGuard.requireProject(), accessGuard.currentUserId(), id));
    }

    private static void requireIdempotencyKey(String key) {
        if (key == null || key.isBlank()) {
            throw new BizException(CommonErrorCode.VALIDATION_FAILED, "缺少 Idempotency-Key 请求头");
        }
    }
}
