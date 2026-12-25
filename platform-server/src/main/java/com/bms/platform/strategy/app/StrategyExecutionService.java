package com.bms.platform.strategy.app;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.bms.platform.shared.error.BizException;
import com.bms.platform.shared.id.SnowflakeIdGenerator;
import com.bms.platform.shared.web.PageResult;
import com.bms.platform.strategy.api.StrategyErrorCode;
import com.bms.platform.strategy.domain.SchedulePlan;
import com.bms.platform.strategy.infra.entity.SceneEntity;
import com.bms.platform.strategy.infra.entity.StrategyExecutionEntity;
import com.bms.platform.strategy.infra.mapper.StrategyExecutionMapper;
import com.bms.platform.strategy.web.dto.StrategyDtos.ExecutionResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 执行记录（M09）：场景异步执行与执行历史查询。
 */
@Service
public class StrategyExecutionService {

    private static final Logger log = LoggerFactory.getLogger(StrategyExecutionService.class);

    private final StrategyExecutionMapper executionMapper;

    private final StrategyActionRunner actionRunner;

    private final SnowflakeIdGenerator idGenerator;

    private final ObjectMapper objectMapper;

    private final ExecutorService strategyExecutor;

    public StrategyExecutionService(StrategyExecutionMapper executionMapper,
            StrategyActionRunner actionRunner, SnowflakeIdGenerator idGenerator,
            ObjectMapper objectMapper,
            @Qualifier("strategyExecutor") ExecutorService strategyExecutor) {
        this.executionMapper = executionMapper;
        this.actionRunner = actionRunner;
        this.idGenerator = idGenerator;
        this.objectMapper = objectMapper;
        this.strategyExecutor = strategyExecutor;
    }

    /** 异步执行场景，返回执行记录 ID。 */
    public long startScene(long projectId, long userId, SceneEntity scene, int intervalS) {
        List<SchedulePlan.Action> actions = sceneActions(scene);
        StrategyExecutionEntity record = new StrategyExecutionEntity();
        record.id = idGenerator.nextId();
        record.projectId = projectId;
        record.triggerType = "SCENE";
        record.sceneId = scene.id;
        record.status = "RUNNING";
        record.totalActions = actions.size();
        record.succeeded = 0;
        record.failed = 0;
        record.detail = List.of();
        record.startedAt = OffsetDateTime.now();
        record.createdBy = userId;
        executionMapper.insert(record);
        Runnable task = () -> runScene(record.id, projectId, scene, actions, intervalS);
        // 事务提交后再执行，避免异步线程读不到刚插入的执行记录。
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    strategyExecutor.submit(task);
                }
            });
        } else {
            strategyExecutor.submit(task);
        }
        return record.id;
    }

    private void runScene(Long executionId, long projectId, SceneEntity scene,
            List<SchedulePlan.Action> actions, int intervalS) {
        StrategyExecutionEntity record = executionMapper.selectById(executionId);
        if (record == null) {
            log.warn("场景执行记录不存在 executionId={}", executionId);
            return;
        }
        StrategyActionRunner.Result result;
        try {
            result = actionRunner.run(projectId, scene.createdBy, actions, intervalS,
                    TriggerSource.SCENE, "场景执行：" + scene.name, scene.failureStrategy);
        } catch (RuntimeException ex) {
            log.error("场景执行异常 executionId={}", executionId, ex);
            result = new StrategyActionRunner.Result(actions.size(), 0, actions.size(), "FAILED",
                    ex.getMessage() == null ? "执行异常" : ex.getMessage(), List.of());
        }
        record.status = result.status();
        record.totalActions = result.total();
        record.succeeded = result.succeeded();
        record.failed = result.failed();
        record.message = truncate(result.message());
        record.detail = StrategyJson.json(result.detail(), objectMapper);
        record.finishedAt = OffsetDateTime.now();
        executionMapper.updateById(record);
    }

    /** 日程触发的执行（同步，由调度线程调用），返回执行记录。 */
    public StrategyExecutionEntity runSchedule(long projectId, long userId, long scheduleId, String name,
            List<SchedulePlan.Action> actions, int intervalS) {
        StrategyExecutionEntity record = new StrategyExecutionEntity();
        record.id = idGenerator.nextId();
        record.projectId = projectId;
        record.triggerType = "SCHEDULE";
        record.scheduleId = scheduleId;
        record.status = "RUNNING";
        record.totalActions = actions.size();
        record.succeeded = 0;
        record.failed = 0;
        record.detail = List.of();
        record.startedAt = OffsetDateTime.now();
        record.createdBy = userId;
        executionMapper.insert(record);
        StrategyActionRunner.Result result = actionRunner.run(projectId, userId, actions, intervalS,
                TriggerSource.SCHEDULE, "日程执行：" + name, "STOP");
        record.status = result.status();
        record.totalActions = result.total();
        record.succeeded = result.succeeded();
        record.failed = result.failed();
        record.message = truncate(result.message());
        record.detail = StrategyJson.json(result.detail(), objectMapper);
        record.finishedAt = OffsetDateTime.now();
        executionMapper.updateById(record);
        return record;
    }

    /** 记录创建人失效导致的停用（无动作执行）。 */
    public void recordDisabled(long projectId, Long sceneId, Long scheduleId, String message) {
        StrategyExecutionEntity record = new StrategyExecutionEntity();
        record.id = idGenerator.nextId();
        record.projectId = projectId;
        record.triggerType = sceneId != null ? "SCENE" : "SCHEDULE";
        record.sceneId = sceneId;
        record.scheduleId = scheduleId;
        record.status = "FAILED";
        record.totalActions = 0;
        record.succeeded = 0;
        record.failed = 0;
        record.message = truncate(message);
        record.detail = List.of();
        record.startedAt = OffsetDateTime.now();
        record.finishedAt = record.startedAt;
        executionMapper.insert(record);
    }

    public PageResult<ExecutionResponse> list(long projectId, Long sceneId, Long scheduleId, int page,
            int size) {
        QueryWrapper<StrategyExecutionEntity> query = new QueryWrapper<StrategyExecutionEntity>()
                .eq("project_id", projectId)
                .orderByDesc("started_at");
        if (sceneId != null) {
            query.eq("scene_id", sceneId);
        }
        if (scheduleId != null) {
            query.eq("schedule_id", scheduleId);
        }
        Page<StrategyExecutionEntity> result = executionMapper.selectPage(new Page<>(page, size), query);
        List<ExecutionResponse> items = new ArrayList<>();
        for (StrategyExecutionEntity entity : result.getRecords()) {
            items.add(toView(entity));
        }
        return new PageResult<>(items, result.getTotal(), page, size);
    }

    public ExecutionResponse require(long projectId, long id) {
        StrategyExecutionEntity entity = executionMapper.selectById(id);
        if (entity == null || !entity.projectId.equals(projectId)) {
            throw new BizException(StrategyErrorCode.EXECUTION_NOT_FOUND, "执行记录不存在");
        }
        return toView(entity);
    }

    public List<SchedulePlan.Action> sceneActions(SceneEntity scene) {
        List<SchedulePlan.Action> actions = new ArrayList<>();
        for (Map<String, Object> row : StrategyJson.maps(scene.actions)) {
            Object pointId = row.get("pointId");
            if (pointId instanceof Number number) {
                actions.add(new SchedulePlan.Action(number.longValue(), row.get("value")));
            }
        }
        return actions;
    }

    private static ExecutionResponse toView(StrategyExecutionEntity entity) {
        return new ExecutionResponse(entity.id, entity.triggerType, entity.sceneId, entity.scheduleId,
                entity.status, entity.totalActions == null ? 0 : entity.totalActions,
                entity.succeeded == null ? 0 : entity.succeeded,
                entity.failed == null ? 0 : entity.failed, entity.message,
                entity.startedAt == null ? null : entity.startedAt.toInstant(),
                entity.finishedAt == null ? null : entity.finishedAt.toInstant(), entity.createdBy);
    }

    private static String truncate(String message) {
        if (message == null) {
            return null;
        }
        return message.length() <= 512 ? message : message.substring(0, 512);
    }
}
