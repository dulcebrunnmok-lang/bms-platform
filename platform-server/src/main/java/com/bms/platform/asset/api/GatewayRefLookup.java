package com.bms.platform.asset.api;

import java.util.List;

/**
 * 项目网关查询（M07）。
 */
public interface GatewayRefLookup {

    /** 项目下启用的网关。 */
    List<GatewayRef> listEnabled(long projectId);
}
