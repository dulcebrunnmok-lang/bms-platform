package com.bms.platform.asset.infra.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.bms.platform.asset.infra.entity.TagNameRuleEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 标签名称推荐规则 Mapper（全局字典，查询显式过滤 project_id）。
 */
@Mapper
public interface TagNameRuleMapper extends BaseMapper<TagNameRuleEntity> {
}
