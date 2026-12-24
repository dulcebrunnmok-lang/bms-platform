package com.bms.platform.realtime.app;

import com.bms.platform.asset.api.PointRef;
import com.bms.platform.realtime.app.view.TimeSeriesResultView;
import java.util.List;
import org.springframework.stereotype.Service;

/**
 * 历史查询门面（realtime.yaml 的 POST /ts/query 与 /ts/export）：
 * 先按数据权限过滤点位，再交给查询引擎或导出任务。
 */
@Service
public class RealtimeQueryService {

    private final RealtimeAccessGuard accessGuard;

    private final TimeSeriesQueryService queryService;

    private final TimeSeriesExportService exportService;

    public RealtimeQueryService(RealtimeAccessGuard accessGuard, TimeSeriesQueryService queryService,
            TimeSeriesExportService exportService) {
        this.accessGuard = accessGuard;
        this.queryService = queryService;
        this.exportService = exportService;
    }

    /** 历史曲线查询；无权访问的点位不出现在结果中。 */
    public TimeSeriesResultView query(long projectId, List<Long> pointIds, TimeSeriesQueryCommand command) {
        return queryService.query(accessGuard.accessiblePoints(projectId, pointIds), command);
    }

    /** 异步导出：返回任务 ID。 */
    public long export(long projectId, List<Long> pointIds, TimeSeriesQueryCommand command) {
        List<PointRef> points = accessGuard.accessiblePoints(projectId, pointIds);
        return exportService.export(projectId, accessGuard.currentUserId(), points, command);
    }
}
