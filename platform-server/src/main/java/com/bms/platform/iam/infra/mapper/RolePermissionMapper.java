package com.bms.platform.iam.infra.mapper;

import com.bms.platform.iam.infra.entity.RolePermissionEntity;
import java.util.Collection;
import java.util.List;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 角色-权限码关联（复合主键，不继承 BaseMapper）。
 */
@Mapper
public interface RolePermissionMapper {

    @Select("SELECT permission_code FROM iam_role_permission WHERE role_id = #{roleId} ORDER BY permission_code")
    List<String> selectCodesByRoleId(@Param("roleId") long roleId);

    /** 批量读取（角色列表页避免 N+1 查询）。 */
    @Select("<script>SELECT role_id, permission_code FROM iam_role_permission WHERE role_id IN "
            + "<foreach collection='roleIds' item='roleId' open='(' separator=',' close=')'>#{roleId}</foreach>"
            + " ORDER BY role_id, permission_code</script>")
    List<RolePermissionEntity> selectByRoleIds(@Param("roleIds") Collection<Long> roleIds);

    @Select("<script>SELECT DISTINCT permission_code FROM iam_role_permission WHERE role_id IN "
            + "<foreach collection='roleIds' item='roleId' open='(' separator=',' close=')'>#{roleId}</foreach>"
            + " ORDER BY permission_code</script>")
    List<String> selectCodesByRoleIds(@Param("roleIds") Collection<Long> roleIds);

    /** 用户的全部权限码（仅统计未删除角色）。 */
    @Select("SELECT DISTINCT rp.permission_code FROM iam_role_permission rp "
            + "JOIN iam_user_role ur ON ur.role_id = rp.role_id "
            + "JOIN iam_role r ON r.id = ur.role_id "
            + "WHERE ur.user_id = #{userId} AND r.deleted = FALSE ORDER BY rp.permission_code")
    List<String> selectCodesByUserId(@Param("userId") long userId);

    @Delete("DELETE FROM iam_role_permission WHERE role_id = #{roleId}")
    int deleteByRoleId(@Param("roleId") long roleId);

    @Insert("INSERT INTO iam_role_permission (role_id, permission_code) VALUES (#{roleId}, #{code})")
    int insertOne(@Param("roleId") long roleId, @Param("code") String code);
}
