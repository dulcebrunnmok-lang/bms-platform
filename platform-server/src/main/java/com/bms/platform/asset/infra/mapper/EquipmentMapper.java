package com.bms.platform.asset.infra.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.bms.platform.asset.infra.entity.EquipmentEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 设备 Mapper（普通 CRUD 由 MyBatis-Plus 生成，自动附加 project_id）。
 */
@Mapper
public interface EquipmentMapper extends BaseMapper<EquipmentEntity> {
}
