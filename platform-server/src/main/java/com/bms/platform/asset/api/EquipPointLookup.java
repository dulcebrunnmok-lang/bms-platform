package com.bms.platform.asset.api;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * 设备与设备下点位的语义查询（M10 组态模板画面运行时解析）。
 *
 * <p>模板画面只绑定 {@code semanticKey}，运行时按传入的设备解析成该设备的具体点位，
 * 因此同类设备可以共用一张画面（domain-model 9.4）。
 */
public interface EquipPointLookup {

    /** 按 ID 读取项目内未删除的设备；不属于当前项目时返回空。 */
    Optional<EquipmentRef> findEquipment(long projectId, long equipId);

    /** 读取设备下未被删除、语义键属于给定集合的点位；语义键不存在时不会出现在结果中。 */
    List<EquipPointRef> findBySemanticKeys(long projectId, long equipId, Collection<String> semanticKeys);
}
