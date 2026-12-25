package com.bms.platform.graphic.app;

import java.util.Map;

/**
 * 组态模块的应用层命令。
 */
public final class GraphicCommands {

    private GraphicCommands() {
    }

    /**
     * 新建或修改画面草稿。
     *
     * @param draftContent 为空表示不修改草稿（修改接口）
     * @param version      乐观锁版本，可为空
     */
    public record GraphicCommand(String name, String kind, String equipType,
            Map<String, Object> draftContent, Integer version) {
    }

    /** 新增图元。 */
    public record SymbolCommand(String code, String name, String category, String svg,
            Integer version) {
    }
}
