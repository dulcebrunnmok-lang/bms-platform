package com.bms.platform.asset.infra.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.bms.platform.asset.infra.entity.DiscoveryRequestEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 设备自动发现请求 Mapper。
 */
@Mapper
public interface DiscoveryRequestMapper extends BaseMapper<DiscoveryRequestEntity> {
}
