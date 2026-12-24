package com.bms.platform.asset.infra.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.bms.platform.asset.infra.entity.DiscoveryResultEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 设备自动发现结果 Mapper。
 */
@Mapper
public interface DiscoveryResultMapper extends BaseMapper<DiscoveryResultEntity> {
}
