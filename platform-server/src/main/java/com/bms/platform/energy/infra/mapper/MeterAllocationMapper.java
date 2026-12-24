package com.bms.platform.energy.infra.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.bms.platform.energy.infra.entity.MeterAllocationEntity;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface MeterAllocationMapper extends BaseMapper<MeterAllocationEntity> {
}
