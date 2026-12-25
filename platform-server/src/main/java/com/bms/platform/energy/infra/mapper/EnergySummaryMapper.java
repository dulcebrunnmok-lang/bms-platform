package com.bms.platform.energy.infra.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.bms.platform.energy.infra.entity.EnergySummaryEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 维度日汇总。
 */
@Mapper
public interface EnergySummaryMapper extends BaseMapper<EnergySummaryEntity> {
}
