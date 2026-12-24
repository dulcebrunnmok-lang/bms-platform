package com.bms.platform.asset.infra.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.bms.platform.asset.infra.entity.UnitDefEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 单位字典 Mapper（全局表，已加入 bms.tenant.ignored-tables）。
 */
@Mapper
public interface UnitDefMapper extends BaseMapper<UnitDefEntity> {
}
