package com.bms.ingest.app;

import com.bms.ingest.domain.GatewayRef;
import com.bms.ingest.domain.PointMeta;
import java.util.Optional;

/**
 * 点位与网关元数据查询入口。
 *
 * <p>M04 只读配置数据：点位归属、值类型、有效范围、心跳周期（domain-model 6、7）。
 * 生产实现从 PostgreSQL 加载并在本地缓存，接口独立以便单元测试注入固定数据。
 */
public interface PointCatalog {

    Optional<PointMeta> point(long pointId);

    /** 按主题中的项目编码与网关编码解析网关；任一不存在时返回空。 */
    Optional<GatewayRef> gateway(String projectCode, String gatewayCode);
}
