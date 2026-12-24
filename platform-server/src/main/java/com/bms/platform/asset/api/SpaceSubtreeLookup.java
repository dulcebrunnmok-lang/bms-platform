package com.bms.platform.asset.api;

import java.util.List;

/**
 * 空间子树查询（M07 用于告警按空间过滤，contracts/openapi/alarm.yaml 的 {@code spaceId} 含子树）。
 */
public interface SpaceSubtreeLookup {

    List<Long> subtreeIds(long projectId, long spaceId);
}
