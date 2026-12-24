package com.bms.platform.asset.infra;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.bms.platform.asset.api.GatewayRef;
import com.bms.platform.asset.api.GatewayRefLookup;
import com.bms.platform.asset.infra.entity.GatewayEntity;
import com.bms.platform.asset.infra.mapper.GatewayMapper;
import com.bms.platform.shared.tenant.TenantIgnore;
import java.util.List;
import org.springframework.stereotype.Service;

/**
 * {@link GatewayRefLookup} 的 M02 实现，供告警引擎判断网关离线与父子抑制。
 */
@Service
public class AssetGatewayRefLookup implements GatewayRefLookup {

    private final GatewayMapper gatewayMapper;

    public AssetGatewayRefLookup(GatewayMapper gatewayMapper) {
        this.gatewayMapper = gatewayMapper;
    }

    @Override
    public List<GatewayRef> listEnabled(long projectId) {
        return TenantIgnore.call(() -> gatewayMapper.selectList(Wrappers.lambdaQuery(GatewayEntity.class)
                        .eq(GatewayEntity::getProjectId, projectId)
                        .eq(GatewayEntity::getEnabled, true)
                        .eq(GatewayEntity::getDeleted, false))
                .stream()
                .map(gateway -> new GatewayRef(gateway.getId(), gateway.getProjectId(),
                        gateway.getCode(), gateway.getName(), !Boolean.FALSE.equals(gateway.getEnabled())))
                .toList());
    }
}
