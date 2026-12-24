package com.bms.platform.shared.asynctask;

import com.bms.platform.shared.tenant.TenantContext;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Service;

/**
 * 异步任务服务（api-design.md 第 4 节）。
 *
 * <p>提交时立即落库为 {@code PENDING} 并返回 taskId，随后在后台线程执行；执行线程会设置
 * {@link TenantContext}，任务体的业务查询与进度回写都受多租户过滤保护。
 */
@Service
public class AsyncTaskService {

    private static final Logger log = LoggerFactory.getLogger(AsyncTaskService.class);

    private final AsyncTaskMapper mapper;

    private final ThreadPoolTaskExecutor executor;

    public AsyncTaskService(AsyncTaskMapper mapper,
            @Qualifier("asyncTaskExecutor") ThreadPoolTaskExecutor executor) {
        this.mapper = mapper;
        this.executor = executor;
    }

    /** 提交任务：返回任务 ID；后台执行体在 {@code PENDING} 落库之后才开始。 */
    public long submit(long projectId, Long userId, String type, AsyncTaskJob job) {
        AsyncTaskEntity entity = new AsyncTaskEntity();
        entity.setProjectId(projectId);
        entity.setType(type);
        entity.setStatus(AsyncTaskStatus.PENDING);
        entity.setProgress(0.0D);
        entity.setCreatedBy(userId);
        entity.setCreatedAt(OffsetDateTime.now(ZoneOffset.UTC));
        mapper.insert(entity);
        long taskId = entity.getId();
        executor.execute(() -> execute(taskId, projectId, userId, job));
        return taskId;
    }

    /** 读取任务；不属于当前项目时返回空。 */
    public Optional<AsyncTaskView> find(long projectId, long taskId) {
        AsyncTaskEntity entity = mapper.selectById(taskId);
        if (entity == null || entity.getProjectId() == null || entity.getProjectId() != projectId) {
            return Optional.empty();
        }
        return Optional.of(toView(entity));
    }

    private void execute(long taskId, long projectId, Long userId, AsyncTaskJob job) {
        TenantContext.set(projectId, userId);
        try {
            update(taskId, AsyncTaskStatus.RUNNING, 0.0D, null, null);
            var result = job.run(progress -> update(taskId, AsyncTaskStatus.RUNNING, progress, null, null));
            update(taskId, AsyncTaskStatus.SUCCESS, 1.0D, result, null);
        } catch (Exception ex) {
            log.error("异步任务执行失败 taskId={}", taskId, ex);
            update(taskId, AsyncTaskStatus.FAILED, null, null, ex.getMessage());
        } finally {
            TenantContext.clear();
        }
    }

    private void update(long taskId, AsyncTaskStatus status, Double progress, java.util.Map<String, Object> result,
            String error) {
        AsyncTaskEntity patch = new AsyncTaskEntity();
        patch.setId(taskId);
        patch.setStatus(status);
        patch.setProgress(progress);
        patch.setResult(result);
        patch.setError(error);
        if (status == AsyncTaskStatus.SUCCESS || status == AsyncTaskStatus.FAILED) {
            patch.setFinishedAt(OffsetDateTime.now(ZoneOffset.UTC));
        }
        mapper.updateById(patch);
    }

    private static AsyncTaskView toView(AsyncTaskEntity entity) {
        return new AsyncTaskView(entity.getId(), entity.getType(), entity.getStatus(), entity.getProgress(),
                entity.getResult(), entity.getError(), entity.getCreatedAt(), entity.getFinishedAt());
    }
}
