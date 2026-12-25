package com.bms.platform.graphic.web;

import com.bms.platform.graphic.api.GraphicPermissionCodes;
import com.bms.platform.graphic.app.GraphicAccessGuard;
import com.bms.platform.graphic.app.GraphicRuntimeService;
import com.bms.platform.graphic.app.GraphicService;
import com.bms.platform.graphic.web.dto.GraphicDtos;
import com.bms.platform.shared.error.BizException;
import com.bms.platform.shared.web.IdempotencyKeyFilter;
import com.bms.platform.shared.web.PageParams;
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
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 组态画面与运行态（M10 T50，contracts/openapi/graphics.yaml）。
 */
@RestController
@RequestMapping("/api/v1/graphics")
public class GraphicController {

    private final GraphicAccessGuard accessGuard;

    private final GraphicService graphicService;

    private final GraphicRuntimeService runtimeService;

    public GraphicController(GraphicAccessGuard accessGuard, GraphicService graphicService,
            GraphicRuntimeService runtimeService) {
        this.accessGuard = accessGuard;
        this.graphicService = graphicService;
        this.runtimeService = runtimeService;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('" + GraphicPermissionCodes.GRAPHIC_READ + "')")
    public GraphicDtos.GraphicPage list(@RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size,
            @RequestParam(required = false) String sort,
            @RequestParam(required = false) String kind,
            @RequestParam(required = false) String equipType) {
        long projectId = accessGuard.requireProject();
        return GraphicWebMapper.toPage(graphicService.list(projectId,
                PageParams.of(page, size, sort), kind, equipType));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('" + GraphicPermissionCodes.GRAPHIC_WRITE + "')")
    public ResponseEntity<GraphicDtos.GraphicResponse> create(
            @RequestHeader(value = IdempotencyKeyFilter.HEADER, required = false) String idempotencyKey,
            @Valid @RequestBody GraphicDtos.GraphicRequest request) {
        requireIdempotencyKey(idempotencyKey);
        long projectId = accessGuard.requireProject();
        var view = graphicService.create(projectId, accessGuard.currentUserId(),
                GraphicWebMapper.toCommand(request));
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(GraphicWebMapper.toResponse(view));
    }

    /** 导入内置模板画面：空调箱、新风机、冷站总图（幂等）。 */
    @PostMapping("/builtin-templates")
    @PreAuthorize("hasAuthority('" + GraphicPermissionCodes.GRAPHIC_WRITE + "')")
    public List<GraphicDtos.GraphicResponse> initBuiltinTemplates() {
        long projectId = accessGuard.requireProject();
        return graphicService.ensureBuiltinTemplates(projectId, accessGuard.currentUserId())
                .stream().map(GraphicWebMapper::toResponse).toList();
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('" + GraphicPermissionCodes.GRAPHIC_READ + "')")
    public GraphicDtos.GraphicResponse get(@PathVariable String id) {
        long projectId = accessGuard.requireProject();
        return GraphicWebMapper.toResponse(graphicService.get(projectId,
                GraphicWebMapper.requireId(id, "id")));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('" + GraphicPermissionCodes.GRAPHIC_WRITE + "')")
    public GraphicDtos.GraphicResponse update(@PathVariable String id,
            @Valid @RequestBody GraphicDtos.GraphicRequest request) {
        long projectId = accessGuard.requireProject();
        return GraphicWebMapper.toResponse(graphicService.update(projectId,
                accessGuard.currentUserId(), GraphicWebMapper.requireId(id, "id"),
                GraphicWebMapper.toCommand(request)));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('" + GraphicPermissionCodes.GRAPHIC_WRITE + "')")
    public ResponseEntity<Void> delete(@PathVariable String id) {
        long projectId = accessGuard.requireProject();
        graphicService.delete(projectId, accessGuard.currentUserId(),
                GraphicWebMapper.requireId(id, "id"));
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}:publish")
    @PreAuthorize("hasAuthority('" + GraphicPermissionCodes.GRAPHIC_WRITE + "')")
    public GraphicDtos.GraphicResponse publish(@PathVariable String id) {
        long projectId = accessGuard.requireProject();
        return GraphicWebMapper.toResponse(graphicService.publish(projectId,
                accessGuard.currentUserId(), GraphicWebMapper.requireId(id, "id")));
    }

    /** 运行态：模板画面传入 equipId，服务端把 semanticKey 解析为该设备的点位。 */
    @GetMapping("/{id}/runtime")
    @PreAuthorize("hasAuthority('" + GraphicPermissionCodes.GRAPHIC_READ + "')")
    public GraphicDtos.GraphicRuntimeResponse runtime(@PathVariable String id,
            @RequestParam(required = false) String equipId) {
        long projectId = accessGuard.requireProject();
        return GraphicWebMapper.toResponse(runtimeService.runtime(projectId,
                GraphicWebMapper.requireId(id, "id"), GraphicWebMapper.id(equipId, "equipId")));
    }

    private static void requireIdempotencyKey(String key) {
        if (key == null || key.isBlank()) {
            throw BizException.invalidArgument("创建画面必须携带 Idempotency-Key 请求头");
        }
    }
}
