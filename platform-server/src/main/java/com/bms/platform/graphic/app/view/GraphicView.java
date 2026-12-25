package com.bms.platform.graphic.app.view;

import java.time.OffsetDateTime;
import java.util.Map;

/**
 * 组态画面视图（含草稿与发布内容）。
 */
public record GraphicView(long id, long projectId, String name, String kind, String equipType,
        Map<String, Object> draftContent, Map<String, Object> publishedContent,
        int publishedVersion, int version, OffsetDateTime createdAt, OffsetDateTime updatedAt) {
}
