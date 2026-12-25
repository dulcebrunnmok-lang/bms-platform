package com.bms.platform.energy.infra.mapper;

import com.bms.platform.energy.infra.entity.EnergyRecomputeTaskEntity;
import java.time.OffsetDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/**
 * 重算队列（domain-model.md 10.4）的领取与完成。
 *
 * <p>领取靠 {@code status = 'PENDING'} 的条件更新实现，多实例下同一条任务只会被一个实例处理。
 */
@Mapper
public interface EnergyRecomputeTaskMapper {

    @Select("SELECT project_id, point_id, value_type, from_ms, to_ms, status, attempts, created_at, claimed_at "
            + "FROM ts_recompute_task WHERE status = 'PENDING' ORDER BY created_at LIMIT #{max}")
    List<EnergyRecomputeTaskEntity> selectPending(@Param("max") int max);

    @Update("UPDATE ts_recompute_task SET status = 'PROCESSING', claimed_at = now(), attempts = attempts + 1 "
            + "WHERE point_id = #{pointId} AND from_ms = #{fromMs} AND to_ms = #{toMs} AND status = 'PENDING'")
    int claim(@Param("pointId") long pointId, @Param("fromMs") long fromMs, @Param("toMs") long toMs);

    @Update("UPDATE ts_recompute_task SET status = #{status}, claimed_at = NULL "
            + "WHERE point_id = #{pointId} AND from_ms = #{fromMs} AND to_ms = #{toMs}")
    int finish(@Param("pointId") long pointId, @Param("fromMs") long fromMs, @Param("toMs") long toMs,
            @Param("status") String status);

    /** 领取超时（实例崩溃）的任务重新入队。 */
    @Update("UPDATE ts_recompute_task SET status = 'PENDING', claimed_at = NULL "
            + "WHERE status = 'PROCESSING' AND claimed_at < #{before}")
    int requeueStale(@Param("before") OffsetDateTime before);
}
