package com.bms.platform.energy.app;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.bms.platform.energy.infra.EnergyCalculationProperties;
import com.bms.platform.energy.infra.entity.EnergyRecomputeTaskEntity;
import com.bms.platform.energy.infra.entity.MeterEntity;
import com.bms.platform.energy.infra.mapper.EnergyRecomputeTaskMapper;
import com.bms.platform.energy.infra.mapper.MeterMapper;
import com.bms.platform.shared.tenant.TenantIgnore;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * 重算队列消费（domain-model.md 10.4、energy-calculation.md 第 10 节）。
 *
 * <p>补传数据到达后，M04 把“点位 + 时间段”写入 {@code ts_recompute_task}；
 * 本服务把点位映射到计量表，重算受影响的小时与日结算，{@code calc_version} 随之加 1。
 */
@Service
public class EnergyRecomputeService {

    private static final Logger LOG = LoggerFactory.getLogger(EnergyRecomputeService.class);

    private static final long HOUR_MILLIS = 3_600_000L;

    private static final int MAX_ATTEMPTS = 3;

    private final EnergyRecomputeTaskMapper taskMapper;

    private final MeterMapper meterMapper;

    private final EnergyCalculationService calculationService;

    private final EnergyCalculationProperties properties;

    public EnergyRecomputeService(EnergyRecomputeTaskMapper taskMapper, MeterMapper meterMapper,
            EnergyCalculationService calculationService, EnergyCalculationProperties properties) {
        this.taskMapper = taskMapper;
        this.meterMapper = meterMapper;
        this.calculationService = calculationService;
        this.properties = properties;
    }

    /**
     * 处理一批重算任务。
     *
     * @return 成功处理的任务数
     */
    public int processBatch() {
        return TenantIgnore.call(() -> {
            taskMapper.requeueStale(OffsetDateTime.now().minus(properties.getRecomputeClaimTimeout()));
            List<EnergyRecomputeTaskEntity> tasks = taskMapper.selectPending(properties.getRecomputeBatchSize());
            int processed = 0;
            for (EnergyRecomputeTaskEntity task : tasks) {
                if (taskMapper.claim(task.pointId, task.fromMs, task.toMs) == 0) {
                    continue;
                }
                try {
                    MeterEntity meter = physicalMeterAtPoint(task.projectId, task.pointId);
                    if (meter != null) {
                        long fromHour = floorHour(task.fromMs) - HOUR_MILLIS;
                        long toHour = ceilHour(task.toMs) + HOUR_MILLIS;
                        calculationService.recalculateRange(task.projectId, meter,
                                Instant.ofEpochMilli(fromHour), Instant.ofEpochMilli(toHour));
                    }
                    taskMapper.finish(task.pointId, task.fromMs, task.toMs, "DONE");
                    processed++;
                } catch (RuntimeException ex) {
                    int attempts = task.attempts == null ? 0 : task.attempts;
                    String status = attempts >= MAX_ATTEMPTS ? "FAILED" : "PENDING";
                    LOG.warn("能耗重算失败 pointId={} [{},{}] attempts={}", task.pointId, task.fromMs,
                            task.toMs, attempts, ex);
                    taskMapper.finish(task.pointId, task.fromMs, task.toMs, status);
                }
            }
            return processed;
        });
    }

    /**
     * 人工触发重算（api-design.md M08 的 POST /energy/recalc）：把指定计量表（为空表示全部
     * 实体表）在区间内的点位写入重算队列，由每 5 分钟的调度异步消费。
     *
     * @return 新入队的任务数
     */
    public int enqueue(long projectId, List<Long> meterIds, long fromMillis, long toMillis) {
        return TenantIgnore.call(() -> {
            QueryWrapper<MeterEntity> wrapper = new QueryWrapper<MeterEntity>()
                    .eq("project_id", projectId).eq("deleted", false)
                    .isNotNull("point_id");
            if (meterIds != null && !meterIds.isEmpty()) {
                wrapper.in("id", meterIds);
            }
            int enqueued = 0;
            for (MeterEntity meter : meterMapper.selectList(wrapper)) {
                if (taskMapper.countExisting(meter.pointId, fromMillis, toMillis) > 0) {
                    continue;
                }
                try {
                    taskMapper.insertTask(projectId, meter.pointId, fromMillis, toMillis);
                    enqueued++;
                } catch (org.springframework.dao.DuplicateKeyException ex) {
                    // 并发触发时同一任务只保留一条。
                }
            }
            return enqueued;
        });
    }

    private MeterEntity physicalMeterAtPoint(long projectId, long pointId) {
        return meterMapper.selectOne(new QueryWrapper<MeterEntity>()
                .eq("project_id", projectId).eq("point_id", pointId).eq("deleted", false));
    }

    private static long floorHour(long millis) {
        return millis - Math.floorMod(millis, HOUR_MILLIS);
    }

    private static long ceilHour(long millis) {
        return floorHour(millis) + (Math.floorMod(millis, HOUR_MILLIS) == 0 ? 0 : HOUR_MILLIS);
    }
}
