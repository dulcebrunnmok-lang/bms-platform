package com.bms.platform.strategy.infra.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.bms.platform.strategy.infra.entity.ScheduleEntity;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface ScheduleMapper extends BaseMapper<ScheduleEntity> {
}
