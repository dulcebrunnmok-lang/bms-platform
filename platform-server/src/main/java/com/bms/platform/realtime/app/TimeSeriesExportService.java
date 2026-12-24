package com.bms.platform.realtime.app;

import com.bms.platform.asset.api.PointRef;
import com.bms.platform.realtime.app.view.TimeSeriesResultView;
import com.bms.platform.shared.asynctask.AsyncTaskService;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;

/**
 * 异步导出历史数据为 CSV（realtime.yaml 的 POST /ts/export）。
 *
 * <p>权限校验与点位过滤在提交任务前完成（后台线程没有登录用户上下文），
 * 任务只负责查询与写文件；任务登记在 {@code async_task}，由 GET /tasks/{taskId} 查询。
 */
@Service
public class TimeSeriesExportService {

    /** 任务类型，见 async_task.type。 */
    public static final String TASK_TYPE = "TS_EXPORT";

    private final TimeSeriesQueryService queryService;

    private final AsyncTaskService asyncTaskService;

    private final CsvExportStorage storage;

    public TimeSeriesExportService(TimeSeriesQueryService queryService, AsyncTaskService asyncTaskService,
            CsvExportStorage storage) {
        this.queryService = queryService;
        this.asyncTaskService = asyncTaskService;
        this.storage = storage;
    }

    /** 提交导出任务，返回任务 ID。 */
    public long export(long projectId, long userId, List<PointRef> points, TimeSeriesQueryCommand command) {
        return asyncTaskService.submit(projectId, userId, TASK_TYPE, progress -> {
            progress.report(0.1D);
            TimeSeriesResultView result = queryService.query(points, command);
            progress.report(0.8D);
            CsvExportStorage.ExportedFile file = storage.write(projectId, SeriesCsvWriter.write(result));
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("fileName", file.fileName());
            payload.put("sizeBytes", file.sizeBytes());
            payload.put("resolution", result.resolution());
            payload.put("series", result.series().size());
            payload.put("rows", result.totalPoints());
            return payload;
        });
    }
}
