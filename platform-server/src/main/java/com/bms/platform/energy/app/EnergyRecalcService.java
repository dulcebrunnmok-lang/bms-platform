package com.bms.platform.energy.app;

import com.bms.platform.asset.api.ProjectLookup;
import com.bms.platform.shared.asynctask.AsyncTaskService;
import com.bms.platform.shared.error.BizException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;

/**
 * 人工触发能耗重算（api-design.md M08 的 POST /energy/recalc）。
 *
 * <p>提交异步任务，把区间内的点位写入重算队列；真正的重算由每 5 分钟的调度消费
 * （energy-calculation.md 第 10 节），与补传数据的重算路径一致。
 */
@Service
public class EnergyRecalcService {

    /** 任务类型，见 async_task.type。 */
    public static final String TASK_TYPE = "ENERGY_RECALC";

    private final EnergyRecomputeService recomputeService;

    private final AsyncTaskService asyncTaskService;

    private final ProjectLookup projectLookup;

    public EnergyRecalcService(EnergyRecomputeService recomputeService,
            AsyncTaskService asyncTaskService, ProjectLookup projectLookup) {
        this.recomputeService = recomputeService;
        this.asyncTaskService = asyncTaskService;
        this.projectLookup = projectLookup;
    }

    /** 提交重算任务，返回任务 ID。 */
    public long recalculate(long projectId, long userId, List<Long> meterIds, LocalDate from,
            LocalDate to) {
        if (from == null || to == null || to.isBefore(from)) {
            throw BizException.invalidArgument("重算区间不合法");
        }
        ZoneId zone = projectLookup.timezone(projectId);
        long fromMillis = from.atStartOfDay(zone).toInstant().toEpochMilli();
        long toMillis = to.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli();
        return asyncTaskService.submit(projectId, userId, TASK_TYPE, progress -> {
            progress.report(0.1D);
            int enqueued = recomputeService.enqueue(projectId, meterIds, fromMillis, toMillis);
            progress.report(0.9D);
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("enqueued", enqueued);
            result.put("from", from.toString());
            result.put("to", to.toString());
            return result;
        });
    }
}
