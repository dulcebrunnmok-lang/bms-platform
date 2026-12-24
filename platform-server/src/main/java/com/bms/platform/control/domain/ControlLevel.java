package com.bms.platform.control.domain;

import java.util.Locale;

/**
 * 控制分级（control-safety.md 第 2 节）。
 *
 * <table>
 *   <tr><th>级别</th><th>二次确认</th><th>填写原因</th><th>渠道限制</th></tr>
 *   <tr><td>L1</td><td>否</td><td>否</td><td>UI、日程、场景、规则、API</td></tr>
 *   <tr><td>L2</td><td>是</td><td>否</td><td>UI、日程、场景、规则</td></tr>
 *   <tr><td>L3</td><td>是</td><td>是</td><td>只允许 UI 人工操作</td></tr>
 * </table>
 */
public enum ControlLevel {

    L1(false, false),
    L2(true, false),
    L3(true, true);

    private final boolean requiresConfirm;
    private final boolean requiresReason;

    ControlLevel(boolean requiresConfirm, boolean requiresReason) {
        this.requiresConfirm = requiresConfirm;
        this.requiresReason = requiresReason;
    }

    public boolean requiresConfirm() {
        return requiresConfirm;
    }

    public boolean requiresReason() {
        return requiresReason;
    }

    /** 该级别是否允许来自指定来源的指令（L3 只允许 UI）。 */
    public boolean allowsSource(CommandSource source) {
        return this != L3 || source == CommandSource.UI;
    }

    /** 解析写策略中的级别；缺失时按最严格的 L3 处理（宁可拒绝，不可误控）。 */
    public static ControlLevel parse(Object raw) {
        if (raw == null) {
            return L3;
        }
        try {
            return valueOf(raw.toString().trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            return L3;
        }
    }
}
