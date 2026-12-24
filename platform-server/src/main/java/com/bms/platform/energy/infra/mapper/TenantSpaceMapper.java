package com.bms.platform.energy.infra.mapper;

import com.bms.platform.energy.infra.entity.TenantSpaceEntity;
import java.util.List;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 租户-空间关系（复合主键）。
 */
@Mapper
public interface TenantSpaceMapper {

    @Select("SELECT space_id FROM tenant_space WHERE tenant_id = #{tenantId} ORDER BY space_id")
    List<Long> selectSpaceIds(@Param("tenantId") long tenantId);

    @Insert("INSERT INTO tenant_space (tenant_id, space_id, project_id) "
            + "VALUES (#{tenantId}, #{spaceId}, #{projectId})")
    int insertOne(@Param("tenantId") long tenantId, @Param("spaceId") long spaceId,
            @Param("projectId") long projectId);

    @Delete("DELETE FROM tenant_space WHERE tenant_id = #{tenantId}")
    int deleteByTenant(@Param("tenantId") long tenantId);
}
