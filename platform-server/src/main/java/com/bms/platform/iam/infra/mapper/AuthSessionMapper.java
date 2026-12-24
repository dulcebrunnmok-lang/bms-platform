package com.bms.platform.iam.infra.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.bms.platform.iam.infra.entity.AuthSessionEntity;
import java.time.OffsetDateTime;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/**
 * 刷新令牌会话 Mapper。
 *
 * <p>{@link #markUsed} 使用条件更新实现“同一 Refresh Token 只能用一次”，
 * 并发请求中只有第一个能成功，其余会被识别为重用。
 */
@Mapper
public interface AuthSessionMapper extends BaseMapper<AuthSessionEntity> {

    @Select("SELECT * FROM iam_auth_session WHERE token_hash = #{tokenHash}")
    AuthSessionEntity selectByTokenHash(@Param("tokenHash") String tokenHash);

    @Update("UPDATE iam_auth_session SET used_at = #{now}, replaced_by_hash = #{replacedBy} "
            + "WHERE token_hash = #{tokenHash} AND used_at IS NULL AND revoked_at IS NULL")
    int markUsed(@Param("tokenHash") String tokenHash, @Param("now") OffsetDateTime now,
            @Param("replacedBy") String replacedBy);

    @Update("UPDATE iam_auth_session SET revoked_at = #{now}, revoked_reason = #{reason} "
            + "WHERE user_id = #{userId} AND revoked_at IS NULL")
    int revokeAllForUser(@Param("userId") long userId, @Param("now") OffsetDateTime now,
            @Param("reason") String reason);

    @Update("UPDATE iam_auth_session SET revoked_at = #{now}, revoked_reason = #{reason} "
            + "WHERE token_hash = #{tokenHash} AND revoked_at IS NULL")
    int revokeByTokenHash(@Param("tokenHash") String tokenHash, @Param("now") OffsetDateTime now,
            @Param("reason") String reason);
}
