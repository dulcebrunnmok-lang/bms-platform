package com.bms.platform.asset.api;

import java.util.Optional;

/**
 * 控制点位查询（M06 使用）：一次返回校验与下发 MQTT 指令所需的全部点位属性。
 *
 * <p>只按项目 + 点位 ID 查询，不存在的点位（含属于其他项目）返回空，避免暴露资源是否存在。
 */
public interface ControlPointLookup {

    Optional<ControlPointRef> find(long projectId, long pointId);
}
