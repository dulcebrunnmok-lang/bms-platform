package com.bms.platform.strategy.app;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.bms.platform.iam.api.AuditTrail;
import com.bms.platform.iam.api.ProjectMemberLookup;
import com.bms.platform.shared.error.BizException;
import com.bms.platform.shared.id.SnowflakeIdGenerator;
import com.bms.platform.shared.web.PageResult;
import com.bms.platform.strategy.api.StrategyErrorCode;
import com.bms.platform.strategy.infra.StrategyProperties;
import com.bms.platform.strategy.infra.entity.SceneEntity;
import com.bms.platform.strategy.infra.mapper.SceneMapper;
import com.bms.platform.strategy.web.dto.StrategyDtos.ActionInput;
import com.bms.platform.strategy.web.dto.StrategyDtos.ExecuteResponse;
import com.bms.platform.strategy.web.dto.StrategyDtos.SceneRequest;
import com.bms.platform.strategy.web.dto.StrategyDtos.SceneResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 场景（M09）：一组按顺序执行的控制动作，执行身份为创建人。
 */
@Service
public class SceneService {

    private final SceneMapper sceneMapper;

    private final StrategyExecutionService executionService;

    private final ProjectMemberLookup projectMemberLookup;

    private final SnowflakeIdGenerator idGenerator;

    private final AuditTrail auditTrail;

    private final ObjectMapper objectMapper;

    private final StrategyProperties properties;

    public SceneService(SceneMapper sceneMapper, StrategyExecutionService executionService,
            ProjectMemberLookup projectMemberLookup, SnowflakeIdGenerator idGenerator,
            AuditTrail auditTrail, ObjectMapper objectMapper, StrategyProperties properties) {
        this.sceneMapper = sceneMapper;
        this.executionService = executionService;
        this.projectMemberLookup = projectMemberLookup;
        this.idGenerator = idGenerator;
        this.auditTrail = auditTrail;
        this.objectMapper = objectMapper;
        this.properties = properties;
    }

    public PageResult<SceneResponse> list(long projectId, int page, int size) {
        Page<SceneEntity> result = sceneMapper.selectPage(new Page<>(page, size),
                new QueryWrapper<SceneEntity>()
                        .eq("project_id", projectId)
                        .eq("deleted", false)
                        .orderByAsc("id"));
        List<SceneResponse> items = new ArrayList<>(result.getRecords().size());
        for (SceneEntity entity : result.getRecords()) {
            items.add(toView(entity));
        }
        return new PageResult<>(items, result.getTotal(), page, size);
    }

    public SceneEntity require(long projectId, long id) {
        SceneEntity entity = sceneMapper.selectOne(new QueryWrapper<SceneEntity>()
                .eq("id", id)
                .eq("project_id", projectId)
                .eq("deleted", false));
        if (entity == null) {
            throw new BizException(StrategyErrorCode.SCENE_NOT_FOUND, "场景不存在");
        }
        return entity;
    }

    public SceneResponse get(long projectId, long id) {
        return toView(require(projectId, id));
    }

    @Transactional
    public SceneResponse create(long projectId, long userId, SceneRequest request) {
        SceneEntity entity = new SceneEntity();
        entity.id = idGenerator.nextId();
        entity.projectId = projectId;
        entity.name = request.name().trim();
        entity.enabled = true;
        entity.intervalS = intervalOf(request.intervalS());
        entity.failureStrategy = failureStrategyOf(request.failureStrategy());
        entity.actions = StrategyJson.json(
                StrategyNormalizer.actions(request.actions(), true, StrategyErrorCode.SCENE_INVALID),
                objectMapper);
        entity.createdBy = userId;
        entity.updatedBy = userId;
        entity.createdAt = OffsetDateTime.now();
        entity.updatedAt = entity.createdAt;
        entity.version = 0;
        entity.deleted = false;
        sceneMapper.insert(entity);
        auditTrail.record("strategy:scene:create", "scene/" + entity.id,
                Map.of("name", entity.name));
        return toView(entity);
    }

    @Transactional
    public SceneResponse update(long projectId, long userId, long id, SceneRequest request) {
        SceneEntity entity = require(projectId, id);
        if (request.version() != null && !request.version().equals(entity.version)) {
            throw new BizException(StrategyErrorCode.SCENE_INVALID, "场景已被他人修改，请刷新后重试");
        }
        entity.name = request.name().trim();
        entity.intervalS = intervalOf(request.intervalS());
        entity.failureStrategy = failureStrategyOf(request.failureStrategy());
        entity.actions = StrategyJson.json(
                StrategyNormalizer.actions(request.actions(), true, StrategyErrorCode.SCENE_INVALID),
                objectMapper);
        entity.updatedBy = userId;
        entity.updatedAt = OffsetDateTime.now();
        entity.version = entity.version + 1;
        sceneMapper.updateById(entity);
        auditTrail.record("strategy:scene:update", "scene/" + id, Map.of("name", entity.name));
        return toView(entity);
    }

    @Transactional
    public void delete(long projectId, long userId, long id) {
        SceneEntity entity = require(projectId, id);
        entity.deleted = true;
        entity.enabled = false;
        entity.updatedBy = userId;
        entity.updatedAt = OffsetDateTime.now();
        entity.version = entity.version + 1;
        sceneMapper.updateById(entity);
        auditTrail.record("strategy:scene:delete", "scene/" + id, Map.of());
    }

    /** 手动执行场景：动作以创建人身份经 M06 控制服务下发。 */
    public ExecuteResponse execute(long projectId, long userId, long id) {
        SceneEntity scene = require(projectId, id);
        if (!Boolean.TRUE.equals(scene.enabled)) {
            throw new BizException(StrategyErrorCode.SCENE_INVALID, "场景已停用");
        }
        if (!projectMemberLookup.userIds(projectId).contains(scene.createdBy)) {
            scene.enabled = false;
            scene.updatedBy = userId;
            scene.updatedAt = OffsetDateTime.now();
            scene.version = scene.version + 1;
            sceneMapper.updateById(scene);
            executionService.recordDisabled(projectId, scene.id, null,
                    "创建人已不在项目内，场景已自动停用");
            auditTrail.record("strategy:scene:disable", "scene/" + id,
                    Map.of("reason", "creator-inactive"));
            throw new BizException(StrategyErrorCode.CREATOR_DISABLED, "创建人已不在项目内，场景已自动停用");
        }
        long executionId = executionService.startScene(projectId, scene.createdBy, scene,
                scene.intervalS == null ? properties.getDefaultIntervalS() : scene.intervalS);
        auditTrail.record("strategy:scene:execute", "scene/" + id,
                Map.of("executionId", executionId));
        return new ExecuteResponse(executionId);
    }

    private int intervalOf(Integer requested) {
        int value = requested == null ? properties.getDefaultIntervalS() : requested;
        if (value < 0) {
            throw new BizException(StrategyErrorCode.SCENE_INVALID, "动作间隔不能为负数");
        }
        return Math.min(value, properties.getMaxIntervalS());
    }

    private static String failureStrategyOf(String requested) {
        String strategy = requested == null || requested.isBlank() ? "STOP" : requested.toUpperCase();
        if (!"STOP".equals(strategy) && !"CONTINUE".equals(strategy)) {
            throw new BizException(StrategyErrorCode.SCENE_INVALID, "失败策略只支持 STOP 或 CONTINUE");
        }
        return strategy;
    }

    private SceneResponse toView(SceneEntity entity) {
        List<ActionInput> actions = new ArrayList<>();
        for (Map<String, Object> row : StrategyJson.maps(entity.actions)) {
            Object pointId = row.get("pointId");
            if (pointId instanceof Number number) {
                actions.add(new ActionInput(number.longValue(), row.get("value")));
            }
        }
        return new SceneResponse(entity.id, entity.name,
                entity.intervalS == null ? properties.getDefaultIntervalS() : entity.intervalS,
                entity.failureStrategy, actions, entity.createdBy, entity.version);
    }
}
