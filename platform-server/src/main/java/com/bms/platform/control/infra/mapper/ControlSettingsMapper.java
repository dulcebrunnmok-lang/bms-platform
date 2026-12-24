package com.bms.platform.control.infra.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.bms.platform.control.infra.entity.ControlSettingsEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 项目控制设置 Mapper。
 */
@Mapper
public interface ControlSettingsMapper extends BaseMapper<ControlSettingsEntity> {
}
