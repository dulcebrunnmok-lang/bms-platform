package com.bms.platform.shared.asynctask;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;

/**
 * 异步任务 Mapper（普通 CRUD 由 MyBatis-Plus 生成，自动附加 project_id）。
 */
@Mapper
public interface AsyncTaskMapper extends BaseMapper<AsyncTaskEntity> {
}
