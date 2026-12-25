package com.bms.platform.graphic.infra.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.bms.platform.graphic.infra.entity.StoredFileEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 上传文件元数据。
 */
@Mapper
public interface StoredFileMapper extends BaseMapper<StoredFileEntity> {
}
