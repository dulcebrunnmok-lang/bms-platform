package com.bms.platform.graphic.web.dto;

import jakarta.validation.constraints.NotBlank;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

/**
 * 组态接口的请求/响应体（contracts/openapi/graphics.yaml）。
 */
public final class GraphicDtos {

    private GraphicDtos() {
    }

    public record GraphicRequest(
            @NotBlank String name,
            @NotBlank String kind,
            String equipType,
            Map<String, Object> draftContent,
            Integer version) {
    }

    public record GraphicResponse(
            String id,
            String projectId,
            String name,
            String kind,
            String equipType,
            Map<String, Object> draftContent,
            Map<String, Object> publishedContent,
            int publishedVersion,
            int version,
            OffsetDateTime createdAt,
            OffsetDateTime updatedAt) {
    }

    public record GraphicPage(List<GraphicResponse> items, long total, int page, int size) {
    }

    public record RuntimeBindingResponse(String elementId, String pointId, String property,
            String semanticKey) {
    }

    public record GraphicRuntimeResponse(String graphicId, int publishedVersion,
            Map<String, Object> content, List<RuntimeBindingResponse> bindings) {
    }

    public record SymbolRequest(
            @NotBlank String code,
            @NotBlank String name,
            String category,
            @NotBlank String svg,
            Integer version) {
    }

    public record SymbolResponse(String id, String projectId, String code, String name,
            String category, String svg, int version) {
    }

    public record FileUploadResponse(String fileId, String url) {
    }
}
