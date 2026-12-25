package com.bms.platform.ops.app;

import org.springframework.stereotype.Service;

/** 采集质量统计（M12）：质量码采样 + 网关在线率。 */
@Service
public class OpsQualityService {

    private final PointQualitySampler qualitySampler;

    private final OpsGatewayService gatewayService;

    public OpsQualityService(PointQualitySampler qualitySampler, OpsGatewayService gatewayService) {
        this.qualitySampler = qualitySampler;
        this.gatewayService = gatewayService;
    }

    public DataQuality quality(long projectId, Long gatewayId) {
        PointQualitySampler.QualitySample sample = qualitySampler.sample(projectId, gatewayId);
        long totalGateways = gatewayService.count(projectId);
        long onlineGateways = gatewayService.list(projectId, Boolean.TRUE).size();
        double onlineRate = totalGateways == 0 ? 0D : (double) onlineGateways / totalGateways;
        return new DataQuality(sample.totalPoints(), sample.stalePoints(), sample.commFailPoints(),
                sample.outOfRangePoints(), Math.round(onlineRate * 10000D) / 10000D);
    }

    /**
     * @param onlineRate 网关在线率（0~1）
     */
    public record DataQuality(int totalPoints, int stalePoints, int commFailPoints,
            int outOfRangePoints, double onlineRate) {
    }
}
