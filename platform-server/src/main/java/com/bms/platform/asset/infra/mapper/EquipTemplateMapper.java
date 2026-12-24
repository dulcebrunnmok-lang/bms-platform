package com.bms.platform.asset.infra.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.bms.platform.asset.infra.entity.EquipTemplateEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 设备模板 Mapper（全局表，已加入 bms.tenant.ignored-tables）。
 */
@Mapper
public interface EquipTemplateMapper extends BaseMapper<EquipTemplateEntity> {
}
