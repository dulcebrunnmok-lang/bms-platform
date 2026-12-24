package com.bms.platform.iam.api;

import java.util.Set;

/**
 * 数据权限查询：其他模块用它把“角色绑定项目 + 空间子树”落到自己的查询条件上
 * （api-design.md 第 2 节：查询接口自动按空间子树过滤）。
 */
public interface DataScopeService {

    /** 用户可访问的项目 ID 集合（来自其角色所属项目）。 */
    Set<Long> accessibleProjectIds(long userId);

    /** 用户是否可访问该项目。 */
    boolean canAccessProject(long userId, long projectId);

    /** 用户在该项目是否拥有“整个项目”的数据权限（角色未限定空间）。 */
    boolean canAccessWholeProject(long userId, long projectId);

    /**
     * 用户在该项目可见的空间子树根节点；返回空集合且 {@link #canAccessWholeProject} 为 false 时表示无权限。
     */
    Set<Long> visibleSpaceRoots(long userId, long projectId);

    /** 指定空间（含子树）是否对用户可见。 */
    boolean isSpaceVisible(long userId, long projectId, long spaceId);
}
