package com.bms.platform.graphic.api;

/**
 * 组态模块权限码（api-design.md 第 2 节），字典见 V202612242700__graphic_init.sql。
 */
public final class GraphicPermissionCodes {

    public static final String GRAPHIC_READ = "gfx:graphic:read";

    public static final String GRAPHIC_WRITE = "gfx:graphic:write";

    public static final String SYMBOL_READ = "gfx:symbol:read";

    public static final String SYMBOL_WRITE = "gfx:symbol:write";

    public static final String FILE_UPLOAD = "gfx:file:upload";

    private GraphicPermissionCodes() {
    }
}
