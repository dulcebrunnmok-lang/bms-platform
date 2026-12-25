package com.bms.platform.control.api;

/**
 * 自动化控制入口（M09 日程与场景）。
 *
 * <p>场景/日程以创建人身份经过 M06 的完整校验流水线（含 L2 二次确认令牌）；
 * 禁止任何模块绕过控制服务直接下发指令（control-safety 8.1）。
 */
public interface AutomationCommandApi {

    /** 场景动作：来源标记为 SCENE。 */
    void writeForScene(long projectId, long userId, long pointId, Object value, String reason);

    /** 日程动作：来源标记为 SCHEDULE。 */
    void writeForSchedule(long projectId, long userId, long pointId, Object value, String reason);
}
