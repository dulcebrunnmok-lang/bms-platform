package com.bms.platform.asset.infra.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.bms.platform.asset.infra.entity.TagDefEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 标签字典 Mapper（全局表，已加入 bms.tenant.ignored-tables）。
 */
@Mapper
public interface TagDefMapper extends BaseMapper<TagDefEntity> {
}
