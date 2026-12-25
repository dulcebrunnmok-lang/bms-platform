package com.bms.platform.strategy.app;

/**
 * 场景/日程动作的下发端口：必须经过 M06 控制服务（control-safety 8.1），禁止直接发 MQTT。
 */
public interface SceneCommandGateway {

    void write(long projectId, long userId, long pointId, Object value, TriggerSource source,
            String reason);
}
