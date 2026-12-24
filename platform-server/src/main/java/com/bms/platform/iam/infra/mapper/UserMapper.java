package com.bms.platform.iam.infra.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.bms.platform.iam.infra.entity.UserEntity;
import java.time.OffsetDateTime;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/**
 * 用户 Mapper（全局表，显式处理 deleted 与登录锁定字段）。
 */
@Mapper
public interface UserMapper extends BaseMapper<UserEntity> {

    /** 用户名不区分大小写查询（唯一索引建在 lower(username) 上）。 */
    @Select("SELECT * FROM iam_user WHERE lower(username) = lower(#{username}) AND deleted = FALSE")
    UserEntity selectByUsername(@Param("username") String username);

    @Update("UPDATE iam_user SET failed_login_count = #{failedCount}, locked_until = #{lockedUntil}, "
            + "updated_at = #{now} WHERE id = #{id}")
    int updateLoginFailure(@Param("id") long id, @Param("failedCount") int failedCount,
            @Param("lockedUntil") OffsetDateTime lockedUntil, @Param("now") OffsetDateTime now);

    @Update("UPDATE iam_user SET failed_login_count = 0, locked_until = NULL, last_login_at = #{now}, "
            + "updated_at = #{now} WHERE id = #{id}")
    int updateLoginSuccess(@Param("id") long id, @Param("now") OffsetDateTime now);
}
