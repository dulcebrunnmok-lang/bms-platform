package com.bms.platform.asset.app.view;

import java.util.List;

/**
 * 采纳设备发现结果后的产出（contracts/openapi/assets.yaml {@code adoptDiscoveryResults}）。
 */
public record AdoptResultView(List<Long> fieldDeviceIds, List<Long> pointIds) {
}
