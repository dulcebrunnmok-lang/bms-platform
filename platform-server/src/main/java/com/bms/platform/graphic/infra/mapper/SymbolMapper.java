package com.bms.platform.graphic.infra.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.bms.platform.graphic.infra.entity.SymbolEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 图元库。
 */
@Mapper
public interface SymbolMapper extends BaseMapper<SymbolEntity> {
}
