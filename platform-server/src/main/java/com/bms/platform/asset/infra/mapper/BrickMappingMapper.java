package com.bms.platform.asset.infra.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.bms.platform.asset.infra.entity.BrickMappingEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * Brick 映射 Mapper（全局表，已加入 bms.tenant.ignored-tables）。
 */
@Mapper
public interface BrickMappingMapper extends BaseMapper<BrickMappingEntity> {
}
