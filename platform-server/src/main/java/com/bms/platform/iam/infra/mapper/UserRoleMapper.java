package com.bms.platform.iam.infra.mapper;

import com.bms.platform.iam.infra.entity.UserRoleEntity;
import java.util.Collection;
import java.util.List;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 用户-角色关联（复合主键，不继承 BaseMapper）。
 */
@Mapper
public interface UserRoleMapper {

    @Select("SELECT role_id FROM iam_user_role WHERE user_id = #{userId} ORDER BY role_id")
    List<Long> selectRoleIds(@Param("userId") long userId);

    /** 批量读取，避免用户列表的 N+1 查询。 */
    @Select("<script>SELECT user_id, role_id FROM iam_user_role WHERE user_id IN "
            + "<foreach collection='userIds' item='userId' open='(' separator=',' close=')'>#{userId}</foreach>"
            + " ORDER BY user_id, role_id</script>")
    List<UserRoleEntity> selectByUserIds(@Param("userIds") Collection<Long> userIds);

    @Delete("DELETE FROM iam_user_role WHERE user_id = #{userId}")
    int deleteByUserId(@Param("userId") long userId);

    @Insert("INSERT INTO iam_user_role (user_id, role_id) VALUES (#{userId}, #{roleId})")
    int insertOne(@Param("userId") long userId, @Param("roleId") long roleId);

    @Select("SELECT COUNT(*) FROM iam_user_role WHERE role_id = #{roleId}")
    long countByRoleId(@Param("roleId") long roleId);

    @Select("<script>SELECT COUNT(*) FROM iam_user_role WHERE role_id IN "
            + "<foreach collection='roleIds' item='roleId' open='(' separator=',' close=')'>#{roleId}</foreach>"
            + "</script>")
    long countByRoleIds(@Param("roleIds") Collection<Long> roleIds);

    /** 角色下的用户（告警站内通知按项目成员推送）。 */
    @Select("<script>SELECT DISTINCT user_id FROM iam_user_role WHERE role_id IN "
            + "<foreach collection='roleIds' item='roleId' open='(' separator=',' close=')'>#{roleId}</foreach>"
            + "</script>")
    List<Long> selectUserIdsByRoleIds(@Param("roleIds") Collection<Long> roleIds);
}
