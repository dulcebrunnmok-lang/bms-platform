package com.bms.platform.iam.infra.mapper;

import com.bms.platform.iam.infra.entity.RoleDataScopeEntity;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import java.util.Collection;
import java.util.List;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 角色数据权限 Mapper。
 */
@Mapper
public interface RoleDataScopeMapper extends BaseMapper<RoleDataScopeEntity> {

    @Select("<script>SELECT * FROM iam_role_data_scope WHERE role_id IN "
            + "<foreach collection='roleIds' item='roleId' open='(' separator=',' close=')'>#{roleId}</foreach>"
            + "</script>")
    List<RoleDataScopeEntity> selectByRoleIds(@Param("roleIds") Collection<Long> roleIds);

    @Delete("DELETE FROM iam_role_data_scope WHERE role_id = #{roleId}")
    int deleteByRoleId(@Param("roleId") long roleId);
}
