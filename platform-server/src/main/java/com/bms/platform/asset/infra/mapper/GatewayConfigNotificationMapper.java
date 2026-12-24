package com.bms.platform.asset.infra.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.bms.platform.asset.infra.entity.GatewayConfigNotificationEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 配置变更通知发件箱 Mapper。
 */
@Mapper
public interface GatewayConfigNotificationMapper extends BaseMapper<GatewayConfigNotificationEntity> {
}
