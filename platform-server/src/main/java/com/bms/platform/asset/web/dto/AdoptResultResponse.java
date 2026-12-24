package com.bms.platform.asset.web.dto;

import java.util.List;

/**
 * 采纳设备发现结果响应体（contracts/openapi/assets.yaml {@code adoptDiscoveryResults}）。
 */
public record AdoptResultResponse(List<String> fieldDeviceIds, List<String> pointIds) {
}
