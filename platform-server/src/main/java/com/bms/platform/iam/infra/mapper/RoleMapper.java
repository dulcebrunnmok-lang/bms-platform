package com.bms.platform.iam.infra.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.bms.platform.iam.infra.entity.RoleEntity;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 角色 Mapper（项目级，SQL 显式带 project_id，见 V202612241200__iam_init.sql 注释）。
 */
@Mapper
public interface RoleMapper extends BaseMapper<RoleEntity> {

    /** 用户可用的角色（跨项目，用于 /me 与数据权限计算）。 */
    @Select("SELECT r.id, r.project_id FROM iam_role r "
            + "JOIN iam_user_role ur ON ur.role_id = r.id "
            + "WHERE ur.user_id = #{userId} AND r.deleted = FALSE")
    List<RoleEntity> selectRolesOfUser(@Param("userId") long userId);
}
