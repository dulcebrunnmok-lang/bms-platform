package com.bms.platform.control.api;

/**
 * 控制模块权限码（api-design.md 第 2 节：{@code {模块}:{资源}:{动作}}）。
 *
 * <p>权限码字典存于 {@code iam_permission} 表，见 V202612242100__control_init.sql。
 */
public final class ControlPermissionCodes {

    /** 下发控制指令（预校验与正式下发）。 */
    public static final String COMMAND_EXECUTE = "ctl:command:execute";

    /** 查看控制指令记录。 */
    public static final String COMMAND_READ = "ctl:command:read";

    /** 查看项目控制设置。 */
    public static final String SETTING_READ = "ctl:setting:read";

    /** 修改项目控制设置（总开关等）。 */
    public static final String SETTING_WRITE = "ctl:setting:write";

    private ControlPermissionCodes() {
    }
}
