package com.bms.platform.ops.app;

import java.time.OffsetDateTime;

/** 采集质量采样（M12）：读取 Redis 实时快照的质量码统计。 */
public interface PointQualitySampler {

    QualitySample sample(long projectId, Long gatewayId);

    /**
     * @param totalPoints     参与统计的点位数
     * @param stalePoints     超时点数
     * @param commFailPoints  通讯失败点数
     * @param outOfRangePoints 越限点数
     */
    record QualitySample(int totalPoints, int stalePoints, int commFailPoints, int outOfRangePoints,
            OffsetDateTime checkedAt) {
    }
}
