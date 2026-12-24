package com.bms.platform.iam.infra.mapper;

import com.bms.platform.iam.infra.entity.AuditLogEntity;
import java.time.OffsetDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 审计日志 Mapper：只提供“追加”和“按游标查询”，从代码层面保证不可修改/删除。
 *
 * <p>数据库侧由 Flyway 迁移中的触发器再次兜底（V202612241200__iam_init.sql）。
 */
@Mapper
public interface AuditLogMapper {

    @Insert("INSERT INTO iam_audit_log (id, project_id, actor_id, action, target, detail, ip, trace_id, at) "
            + "VALUES (#{id}, #{projectId}, #{actorId}, #{action}, #{target}, #{detail}, #{ip}, #{traceId}, #{at})")
    int insert(AuditLogEntity log);

    /** 按 ID 倒序的游标分页；cursor 为上一页最后一条的 ID。 */
    @Select("<script>SELECT * FROM iam_audit_log WHERE project_id = #{projectId}"
            + "<if test='cursor != null'> AND id &lt; #{cursor}</if>"
            + "<if test='from != null'> AND at &gt;= #{from}</if>"
            + "<if test='to != null'> AND at &lt;= #{to}</if>"
            + "<if test='actorId != null'> AND actor_id = #{actorId}</if>"
            + "<if test='action != null and action != \"\"'> AND action = #{action}</if>"
            + " ORDER BY id DESC LIMIT #{limit}</script>")
    List<AuditLogEntity> selectSlice(@Param("projectId") long projectId,
            @Param("cursor") Long cursor,
            @Param("from") OffsetDateTime from,
            @Param("to") OffsetDateTime to,
            @Param("actorId") Long actorId,
            @Param("action") String action,
            @Param("limit") int limit);
}
