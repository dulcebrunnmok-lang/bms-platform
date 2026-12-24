package com.bms.platform.control.infra.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.bms.platform.control.infra.entity.MaintenanceLockEntity;
import java.time.OffsetDateTime;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 设备检修锁定 Mapper。
 */
@Mapper
public interface MaintenanceLockMapper extends BaseMapper<MaintenanceLockEntity> {

    /** 当前有效的锁定（未解锁且未到预计解锁时间）；没有时返回 null。 */
    @Select("""
            SELECT * FROM control_maintenance_lock
            WHERE project_id = #{projectId}
              AND equip_id = #{equipId}
              AND unlocked_at IS NULL
              AND expected_unlock_at > #{now}
            ORDER BY id DESC
            LIMIT 1
            """)
    MaintenanceLockEntity selectActive(@Param("projectId") long projectId, @Param("equipId") long equipId,
            @Param("now") OffsetDateTime now);
}
