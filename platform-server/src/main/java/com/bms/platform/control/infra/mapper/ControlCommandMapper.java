package com.bms.platform.control.infra.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.bms.platform.control.infra.entity.ControlCommandEntity;
import java.time.OffsetDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 控制指令 Mapper（普通 CRUD 由 MyBatis-Plus 生成，自动附加 project_id）。
 */
@Mapper
public interface ControlCommandMapper extends BaseMapper<ControlCommandEntity> {

    /**
     * 超时扫描：跨项目查询，必须由调用方在 {@code TenantIgnore} 中执行（dev-conventions 3.2）。
     */
    @Select("""
            SELECT * FROM control_command
            WHERE status IN ('PENDING', 'SENT')
              AND timeout_at IS NOT NULL
              AND timeout_at < #{now}
            """)
    List<ControlCommandEntity> selectTimedOut(@Param("now") OffsetDateTime now);
}
