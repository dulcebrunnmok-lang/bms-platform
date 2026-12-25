package com.bms.platform.energy.infra.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.bms.platform.energy.infra.entity.EnergySettlementDiffEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 重算差异记录。
 */
@Mapper
public interface EnergySettlementDiffMapper extends BaseMapper<EnergySettlementDiffEntity> {
}
