package com.bms.platform.asset.api;

import java.util.Collection;
import java.util.List;

/**
 * 点位基础信息查询（供 M05 实时与历史查询使用）。
 *
 * <p>本接口只做“项目内的点位读取”，数据权限（空间子树）由调用方用
 * {@link SpaceVisibilityLookup} 的结果过滤（api-design.md 第 2 节）。
 */
public interface PointLookup {

    /** 按 ID 批量读取项目内未删除的点位；不存在的 ID 直接忽略。 */
    List<PointRef> findByIds(long projectId, Collection<Long> pointIds);

    /** 按语义键批量读取项目内未删除的点位（报表按运行状态点位统计运行时长）。 */
    default List<PointRef> findBySemanticKeys(long projectId, Collection<String> semanticKeys) {
        return List.of();
    }
}
