package com.bms.platform.energy.infra.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import java.time.OffsetDateTime;

/**
 * 重算任务（domain-model.md 10.4：{@code ts_recompute_task}，由 M04 写入）。
 *
 * <p>主键是 (point_id, from_ms, to_ms)，因此不使用 MyBatis-Plus 的 ID 映射。
 */
@TableName("ts_recompute_task")
public class EnergyRecomputeTaskEntity {

    public Long projectId;

    public Long pointId;

    public String valueType;

    public Long fromMs;

    public Long toMs;

    public String status;

    public Integer attempts;

    public OffsetDateTime createdAt;

    public OffsetDateTime claimedAt;
}
