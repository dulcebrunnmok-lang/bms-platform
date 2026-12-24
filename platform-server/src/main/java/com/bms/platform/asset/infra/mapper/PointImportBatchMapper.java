package com.bms.platform.asset.infra.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.bms.platform.asset.infra.entity.PointImportBatchEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 点位批量导入批次 Mapper。
 */
@Mapper
public interface PointImportBatchMapper extends BaseMapper<PointImportBatchEntity> {
}
