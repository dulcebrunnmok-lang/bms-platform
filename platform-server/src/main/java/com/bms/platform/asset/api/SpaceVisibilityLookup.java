package com.bms.platform.asset.api;

import java.util.List;

/**
 * 当前用户在某项目可见的空间 ID（数据权限：项目 + 空间子树，api-design.md 第 2 节）。
 *
 * <p>由 M02 的空间树实现物化路径前缀匹配；M05 用它过滤点位，避免逐点查询空间路径。
 */
public interface SpaceVisibilityLookup {

    /** 可见空间 ID 列表；拥有整个项目权限时返回项目内全部空间。 */
    List<Long> visibleSpaceIds(long projectId);
}
