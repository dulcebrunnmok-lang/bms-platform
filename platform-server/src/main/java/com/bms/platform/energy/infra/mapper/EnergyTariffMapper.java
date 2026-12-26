package com.bms.platform.energy.infra.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.bms.platform.energy.infra.entity.EnergyTariffEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 能耗费率。
 */
@Mapper
public interface EnergyTariffMapper extends BaseMapper<EnergyTariffEntity> {
}
