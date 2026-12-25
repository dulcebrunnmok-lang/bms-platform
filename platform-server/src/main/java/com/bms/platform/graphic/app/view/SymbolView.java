package com.bms.platform.graphic.app.view;

/**
 * 图元视图。
 */
public record SymbolView(long id, Long projectId, String code, String name, String category,
        String svg, int version) {
}
