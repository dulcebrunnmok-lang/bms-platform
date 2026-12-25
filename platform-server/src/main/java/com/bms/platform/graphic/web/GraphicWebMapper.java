package com.bms.platform.graphic.web;

import com.bms.platform.graphic.app.GraphicCommands;
import com.bms.platform.graphic.app.view.GraphicRuntimeView;
import com.bms.platform.graphic.app.view.GraphicView;
import com.bms.platform.graphic.app.view.SymbolView;
import com.bms.platform.graphic.web.dto.GraphicDtos;
import com.bms.platform.shared.error.BizException;
import com.bms.platform.shared.web.PageResult;

/**
 * 组态的 web ↔ app 映射：ID 以字符串传输（api-design.md 1）。
 */
final class GraphicWebMapper {

    private GraphicWebMapper() {
    }

    static GraphicCommands.GraphicCommand toCommand(GraphicDtos.GraphicRequest request) {
        return new GraphicCommands.GraphicCommand(request.name(), request.kind(), request.equipType(),
                request.draftContent(), request.version());
    }

    static GraphicCommands.SymbolCommand toCommand(GraphicDtos.SymbolRequest request) {
        return new GraphicCommands.SymbolCommand(request.code(), request.name(), request.category(),
                request.svg(), request.version());
    }

    static GraphicDtos.GraphicResponse toResponse(GraphicView view) {
        return new GraphicDtos.GraphicResponse(text(view.id()), text(view.projectId()), view.name(),
                view.kind(), view.equipType(), view.draftContent(), view.publishedContent(),
                view.publishedVersion(), view.version(), view.createdAt(), view.updatedAt());
    }

    static GraphicDtos.GraphicPage toPage(PageResult<GraphicView> page) {
        return new GraphicDtos.GraphicPage(page.items().stream().map(GraphicWebMapper::toResponse).toList(),
                page.total(), page.page(), page.size());
    }

    static GraphicDtos.GraphicRuntimeResponse toResponse(GraphicRuntimeView view) {
        return new GraphicDtos.GraphicRuntimeResponse(text(view.graphicId()), view.publishedVersion(),
                view.content(), view.bindings().stream()
                        .map(binding -> new GraphicDtos.RuntimeBindingResponse(binding.elementId(),
                                text(binding.pointId()), binding.property(), binding.semanticKey()))
                        .toList());
    }

    static GraphicDtos.SymbolResponse toResponse(SymbolView view) {
        return new GraphicDtos.SymbolResponse(text(view.id()), text(view.projectId()), view.code(),
                view.name(), view.category(), view.svg(), view.version());
    }

    static Long id(String raw, String field) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return Long.parseLong(raw.trim());
        } catch (NumberFormatException ex) {
            throw BizException.invalidArgument(field + " 必须是数字 ID");
        }
    }

    static long requireId(String raw, String field) {
        Long value = id(raw, field);
        if (value == null) {
            throw BizException.invalidArgument(field + " 不能为空");
        }
        return value;
    }

    private static String text(Long value) {
        return value == null ? null : value.toString();
    }

    private static String text(long value) {
        return Long.toString(value);
    }
}
