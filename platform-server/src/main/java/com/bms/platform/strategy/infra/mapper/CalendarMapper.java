package com.bms.platform.strategy.infra.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.bms.platform.strategy.infra.entity.CalendarEntity;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface CalendarMapper extends BaseMapper<CalendarEntity> {
}
