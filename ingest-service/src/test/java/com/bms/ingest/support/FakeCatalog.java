package com.bms.ingest.support;

import com.bms.ingest.app.PointCatalog;
import com.bms.ingest.domain.GatewayRef;
import com.bms.ingest.domain.PointMeta;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/** 测试用点位目录：固定数据，不依赖数据库。 */
public class FakeCatalog implements PointCatalog {

    private final Map<Long, PointMeta> points = new HashMap<>();

    private final Map<String, GatewayRef> gateways = new HashMap<>();

    public FakeCatalog withGateway(GatewayRef gateway) {
        gateways.put(gateway.projectCode() + '/' + gateway.gatewayCode(), gateway);
        return this;
    }

    public FakeCatalog withPoint(PointMeta point) {
        points.put(point.pointId(), point);
        return this;
    }

    @Override
    public Optional<PointMeta> point(long pointId) {
        return Optional.ofNullable(points.get(pointId));
    }

    @Override
    public Optional<GatewayRef> gateway(String projectCode, String gatewayCode) {
        return Optional.ofNullable(gateways.get(projectCode + '/' + gatewayCode));
    }
}
