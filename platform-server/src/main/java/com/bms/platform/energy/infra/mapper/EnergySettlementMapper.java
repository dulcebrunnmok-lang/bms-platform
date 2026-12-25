package com.bms.platform.energy.infra.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.bms.platform.energy.infra.entity.EnergySettlementEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 单表日结算。
 */
@Mapper
public interface EnergySettlementMapper extends BaseMapper<EnergySettlementEntity> {
}
