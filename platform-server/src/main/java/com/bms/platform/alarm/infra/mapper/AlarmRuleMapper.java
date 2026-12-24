package com.bms.platform.alarm.infra.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.bms.platform.alarm.infra.entity.AlarmRuleEntity;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface AlarmRuleMapper extends BaseMapper<AlarmRuleEntity> {
}
