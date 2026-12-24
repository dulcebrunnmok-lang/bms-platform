package com.bms.platform.iam.api;

import java.util.Optional;

/**
 * 空间路径查询（由 M02 资产模块实现，供 IAM 计算空间子树）。
 *
 * <p>空间使用物化路径 {@code /101/205/}（domain-model 4.3），子树判断等价于路径前缀匹配。
 * M02 落地前没有实现类，{@link DataScopeService} 退化为只允许精确匹配的空间。
 */
public interface SpacePathLookup {

    /**
     * 返回空间在所属项目内的物化路径，如 {@code /101/205/}。
     *
     * @param projectId 项目 ID
     * @param spaceId   空间 ID
     * @return 路径；空间不存在或不属于该项目时为空
     */
    Optional<String> pathOf(long projectId, long spaceId);
}
