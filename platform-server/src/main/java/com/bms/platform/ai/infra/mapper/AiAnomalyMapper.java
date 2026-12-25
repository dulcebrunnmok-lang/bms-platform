package com.bms.platform.ai.infra.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.bms.platform.ai.infra.entity.AiAnomalyEntity;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface AiAnomalyMapper extends BaseMapper<AiAnomalyEntity> {
}
