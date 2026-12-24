package com.bms.ingest.infra;

import com.bms.platform.timeseries.api.PointValueType;
import com.bms.platform.timeseries.api.RecomputeQueue;
import com.bms.platform.timeseries.api.RecomputeTask;
import java.util.List;
import javax.sql.DataSource;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 重算队列的 PostgreSQL 实现（domain-model 10.4）。
 *
 * <p>T05 只定义了 {@link RecomputeQueue} 的行为，存储方案在 T23 确定：选 PostgreSQL 而不是 Redis Stream，
 * 原因是重算任务需要被平台侧定时任务跨实例、可重试地消费，并保留 attempts 便于排查；
 * Redis 数据“可以完全丢失”（domain-model 第 11 节），不适合承载需要补偿的业务任务。
 *
 * <p>幂等：主键为 {@code (point_id, from_ms, to_ms)}，重复入队会把任务重置为 PENDING；
 * 重复的“点位 + 时间段”不会产生重复计算。
 */
public class JdbcRecomputeQueue implements RecomputeQueue {

    private static final String ENQUEUE_SQL = """
            INSERT INTO ts_recompute_task (project_id, point_id, value_type, from_ms, to_ms)
            VALUES (?, ?, ?, ?, ?)
            ON CONFLICT (point_id, from_ms, to_ms)
            DO UPDATE SET status = 'PENDING', attempts = 0, claimed_at = NULL
            """;

    /** 取出即标记为处理中，SKIP LOCKED 保证多实例并行且不重复领取。 */
    private static final String POLL_SQL = """
            WITH picked AS (
                SELECT point_id, from_ms, to_ms
                FROM ts_recompute_task
                WHERE status = 'PENDING'
                ORDER BY created_at
                LIMIT ?
                FOR UPDATE SKIP LOCKED
            )
            UPDATE ts_recompute_task t
            SET status = 'PROCESSING', claimed_at = now(), attempts = t.attempts + 1
            FROM picked
            WHERE t.point_id = picked.point_id AND t.from_ms = picked.from_ms AND t.to_ms = picked.to_ms
            RETURNING t.project_id, t.point_id, t.value_type, t.from_ms, t.to_ms
            """;

    private static final String SIZE_SQL = "SELECT count(*) FROM ts_recompute_task WHERE status = 'PENDING'";

    private final JdbcTemplate jdbcTemplate;

    public JdbcRecomputeQueue(DataSource metadataDataSource) {
        this.jdbcTemplate = new JdbcTemplate(metadataDataSource);
    }

    @Override
    public void enqueue(RecomputeTask task) {
        jdbcTemplate.update(ENQUEUE_SQL, task.projectId(), task.pointId(), task.type().name(),
                task.fromMillis(), task.toMillis());
    }

    @Override
    public List<RecomputeTask> poll(int max) {
        return jdbcTemplate.query(POLL_SQL, (rs, rowNum) -> new RecomputeTask(
                rs.getLong(1), rs.getLong(2), PointValueType.valueOf(rs.getString(3)),
                rs.getLong(4), rs.getLong(5)), max);
    }

    @Override
    public int size() {
        Integer count = jdbcTemplate.queryForObject(SIZE_SQL, Integer.class);
        return count == null ? 0 : count;
    }
}
