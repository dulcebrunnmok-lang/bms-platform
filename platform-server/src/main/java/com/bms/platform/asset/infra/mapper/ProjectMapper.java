package com.bms.platform.asset.infra.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.bms.platform.asset.infra.entity.ProjectEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 项目 Mapper（租户根表，已加入 bms.tenant.ignored-tables，查询显式带 id）。
 */
@Mapper
public interface ProjectMapper extends BaseMapper<ProjectEntity> {
}
