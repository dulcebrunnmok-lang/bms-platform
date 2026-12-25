package com.bms.platform.graphic.web;

import com.bms.platform.graphic.api.GraphicPermissionCodes;
import com.bms.platform.graphic.app.GraphicAccessGuard;
import com.bms.platform.graphic.app.SymbolService;
import com.bms.platform.graphic.web.dto.GraphicDtos;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 图元库（M10 T50）：内置图元与项目自定义图元。
 */
@RestController
@RequestMapping("/api/v1/symbols")
public class SymbolController {

    private final GraphicAccessGuard accessGuard;

    private final SymbolService symbolService;

    public SymbolController(GraphicAccessGuard accessGuard, SymbolService symbolService) {
        this.accessGuard = accessGuard;
        this.symbolService = symbolService;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('" + GraphicPermissionCodes.SYMBOL_READ + "')")
    public List<GraphicDtos.SymbolResponse> list() {
        long projectId = accessGuard.requireProject();
        return symbolService.list(projectId).stream().map(GraphicWebMapper::toResponse).toList();
    }

    @PostMapping
    @PreAuthorize("hasAuthority('" + GraphicPermissionCodes.SYMBOL_WRITE + "')")
    public ResponseEntity<GraphicDtos.SymbolResponse> create(
            @Valid @RequestBody GraphicDtos.SymbolRequest request) {
        long projectId = accessGuard.requireProject();
        var view = symbolService.create(projectId, accessGuard.currentUserId(),
                GraphicWebMapper.toCommand(request));
        return ResponseEntity.status(HttpStatus.CREATED).body(GraphicWebMapper.toResponse(view));
    }
}
