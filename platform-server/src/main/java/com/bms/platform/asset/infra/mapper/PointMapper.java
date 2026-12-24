package com.bms.platform.asset.infra.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.bms.platform.asset.infra.entity.PointEntity;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 点位 Mapper（普通 CRUD 由 MyBatis-Plus 生成，自动附加 project_id）。
 */
@Mapper
public interface PointMapper extends BaseMapper<PointEntity> {

    /**
     * 网关下所有启用点位的 ID（channel → field_device → point）。
     *
     * <p>调用方必须是网关配置接口：网关请求没有项目上下文，需在 {@code TenantIgnore} 中执行，
     * 因此这里显式过滤 project_id（dev-conventions 3.2）。
     */
    @Select("""
            SELECT p.id
            FROM point p
            JOIN field_device d ON d.id = p.field_device_id
            JOIN channel c ON c.id = d.channel_id
            WHERE c.gateway_id = #{gatewayId}
              AND p.project_id = #{projectId}
              AND p.enabled = TRUE
              AND p.deleted = FALSE
              AND d.deleted = FALSE
              AND c.deleted = FALSE
            ORDER BY p.code
            """)
    List<Long> selectEnabledIdsByGateway(@Param("projectId") long projectId, @Param("gatewayId") long gatewayId);
}
