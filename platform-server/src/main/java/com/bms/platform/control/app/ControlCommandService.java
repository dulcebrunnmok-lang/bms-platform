package com.bms.platform.control.app;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.bms.platform.asset.api.ControlPointRef;
import com.bms.platform.control.api.ControlErrorCode;
import com.bms.platform.control.app.view.CommandView;
import com.bms.platform.control.app.view.PrepareView;
import com.bms.platform.control.app.view.ValidationOutcome;
import com.bms.platform.control.domain.CommandAction;
import com.bms.platform.control.domain.CommandSource;
import com.bms.platform.control.domain.CommandStatus;
import com.bms.platform.control.domain.ControlSettings;
import com.bms.platform.control.domain.ReadbackSpec;
import com.bms.platform.control.infra.entity.ControlCommandEntity;
import com.bms.platform.control.infra.mapper.ControlCommandMapper;
import com.bms.platform.realtime.api.CurrentValue;
import com.bms.platform.realtime.api.CurrentValueLookup;
import com.bms.platform.shared.error.BizException;
import com.bms.platform.shared.id.SnowflakeIdGenerator;
import com.bms.platform.shared.web.PageParams;
import com.bms.platform.shared.web.PageResult;
import com.bms.platform.shared.web.TraceId;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * 控制指令服务（M06）：预校验、正式下发、指令记录查询。
 *
 * <p>状态流转见 control-safety.md 第 5 节：PENDING → SENT → SUCCESS / FAILED / TIMEOUT。
 */
@Service
public class ControlCommandService {

    private static final Logger log = LoggerFactory.getLogger(ControlCommandService.class);

    private final ControlValidationService validationService;

    private final ControlCommandMapper commandMapper;

    private final SnowflakeIdGenerator idGenerator;

    private final MqttPublisher mqttPublisher;

    private final CommandLock commandLock;

    private final ConfirmTokenStore confirmTokenStore;

    private final CurrentValueLookup currentValueLookup;

    private final ObjectMapper objectMapper;

    private final Duration confirmTokenTtl;

    private final Duration commandExpire;

    public ControlCommandService(ControlValidationService validationService, ControlCommandMapper commandMapper,
            SnowflakeIdGenerator idGenerator, MqttPublisher mqttPublisher, CommandLock commandLock,
            ConfirmTokenStore confirmTokenStore, CurrentValueLookup currentValueLookup, ObjectMapper objectMapper,
            @Value("${bms.control.confirm-token-ttl:60s}") Duration confirmTokenTtl,
            @Value("${bms.control.command-expire:30s}") Duration commandExpire) {
        this.validationService = validationService;
        this.commandMapper = commandMapper;
        this.idGenerator = idGenerator;
        this.mqttPublisher = mqttPublisher;
        this.commandLock = commandLock;
        this.confirmTokenStore = confirmTokenStore;
        this.currentValueLookup = currentValueLookup;
        this.objectMapper = objectMapper;
        this.confirmTokenTtl = confirmTokenTtl;
        this.commandExpire = commandExpire;
    }

    /** POST /control/commands:prepare：执行校验第 1~10 步，需要二次确认时返回 confirmToken。 */
    public PrepareView prepare(long projectId, long userId, CommandIntent intent) {
        ValidationOutcome outcome = validationService.validate(false, projectId, userId, 0L, intent);
        ControlPointRef point = outcome.point();
        CurrentValue current = point == null ? null
                : currentValueLookup.read(List.of(point.id())).get(point.id());
        String confirmToken = null;
        Instant confirmExpiresAt = null;
        if (outcome.validation().allowed() && outcome.policy().requiresConfirm()) {
            confirmExpiresAt = Instant.now().plus(confirmTokenTtl);
            confirmToken = confirmTokenStore.issue(new ConfirmTokenPayload(projectId, userId, intent.pointId(),
                    intent.action().name(), valueJson(intent.value()), confirmExpiresAt), confirmTokenTtl);
        }
        return new PrepareView(
                outcome.validation().allowed(),
                intent.pointId(),
                current == null ? null : current.value(),
                current == null ? null : current.quality(),
                intent.value(),
                point == null ? null : point.unit(),
                outcome.level().name(),
                outcome.policy().requiresConfirm(),
                outcome.policy().requiresReason(),
                confirmToken,
                confirmExpiresAt,
                outcome.validation().checks());
    }

    /** POST /control/commands：正式下发。校验失败记录 REJECTED 指令并按错误码返回。 */
    public CommandView execute(long projectId, long userId, CommandIntent intent) {
        long commandId = idGenerator.nextId();
        ValidationOutcome outcome = validationService.validate(true, projectId, userId, commandId, intent);
        if (!outcome.validation().allowed()) {
            if (outcome.lockHeld()) {
                commandLock.unlock(projectId, intent.pointId(), commandId);
            }
            ControlErrorCode errorCode = ControlErrorCode.byCode(outcome.validation().failureCode()
                    .orElse(ControlErrorCode.VALUE_INVALID.code()));
            String message = outcome.validation().failureMessage().orElse(errorCode.title());
            recordRejected(projectId, userId, commandId, intent, outcome, errorCode, message);
            throw new BizException(errorCode, message);
        }
        ControlPointRef point = outcome.point();
        ControlSettings settings = outcome.settings();
        Instant sentAt = Instant.now();
        Instant expireAt = sentAt.plus(commandExpire);
        Instant timeoutAt = expireAt.plusMillis(outcome.policy().readback().timeoutMs());

        ControlCommandEntity entity = new ControlCommandEntity();
        entity.setId(commandId);
        entity.setProjectId(projectId);
        entity.setPointId(intent.pointId());
        entity.setEquipId(point.equipId());
        entity.setGatewayId(point.gatewayId());
        entity.setAction(intent.action());
        entity.setTargetValue(intent.value());
        entity.setSource(intent.source());
        entity.setRequestedBy(userId);
        entity.setStatus(CommandStatus.PENDING);
        entity.setReason(intent.reason());
        entity.setExpireAt(toOffsetDateTime(expireAt));
        entity.setTimeoutAt(toOffsetDateTime(timeoutAt));
        entity.setTraceId(TraceId.current());
        entity.setCreatedAt(toOffsetDateTime(sentAt));
        entity.setUpdatedAt(toOffsetDateTime(sentAt));
        commandMapper.insert(entity);

        String payload = envelope(commandId, intent, outcome.policy().readback(),
                priority(outcome, settings, intent.source()), expireAt);
        String topic = point.projectCode() + "/" + point.gatewayCode() + "/cmd";
        try {
            mqttPublisher.publish(topic, payload);
        } catch (RuntimeException ex) {
            log.warn("MQTT 指令下发失败 cmdId={} topic={}", commandId, topic, ex);
            commandMapper.update(null, Wrappers.lambdaUpdate(ControlCommandEntity.class)
                    .eq(ControlCommandEntity::getId, commandId)
                    .eq(ControlCommandEntity::getStatus, CommandStatus.PENDING)
                    .set(ControlCommandEntity::getStatus, CommandStatus.FAILED)
                    .set(ControlCommandEntity::getRejectReason, "MQTT 下发失败：" + ex.getMessage())
                    .set(ControlCommandEntity::getUpdatedAt, toOffsetDateTime(Instant.now())));
            commandLock.unlock(projectId, intent.pointId(), commandId);
            throw new BizException(ControlErrorCode.PUBLISH_FAILED, "控制指令下发失败，请检查 MQTT 连接");
        }

        // 回执可能先于本次更新到达：只在仍为 PENDING 时推进到 SENT
        commandMapper.update(null, Wrappers.lambdaUpdate(ControlCommandEntity.class)
                .eq(ControlCommandEntity::getId, commandId)
                .eq(ControlCommandEntity::getStatus, CommandStatus.PENDING)
                .set(ControlCommandEntity::getStatus, CommandStatus.SENT)
                .set(ControlCommandEntity::getSentAt, toOffsetDateTime(sentAt))
                .set(ControlCommandEntity::getUpdatedAt, toOffsetDateTime(sentAt)));
        return getCommand(projectId, commandId);
    }

    /** GET /control/commands：分页查询指令记录。 */
    public PageResult<CommandView> list(long projectId, PageParams params, Long pointId, String status,
            Instant from, Instant to) {
        CommandStatus statusFilter = status == null || status.isBlank() ? null : parseStatus(status);
        LambdaQueryWrapper<ControlCommandEntity> wrapper = Wrappers.lambdaQuery(ControlCommandEntity.class)
                .eq(ControlCommandEntity::getProjectId, projectId)
                .eq(pointId != null, ControlCommandEntity::getPointId, pointId)
                .eq(statusFilter != null, ControlCommandEntity::getStatus, statusFilter)
                .ge(from != null, ControlCommandEntity::getCreatedAt, toOffsetDateTime(from))
                .lt(to != null, ControlCommandEntity::getCreatedAt, toOffsetDateTime(to));
        applySort(wrapper, params);
        Page<ControlCommandEntity> page = commandMapper.selectPage(new Page<>(params.page(), params.size()), wrapper);
        List<CommandView> items = new ArrayList<>(page.getRecords().size());
        for (ControlCommandEntity entity : page.getRecords()) {
            items.add(toView(entity));
        }
        return new PageResult<>(items, page.getTotal(), params.page(), params.size());
    }

    /** GET /control/commands/{id}。 */
    public CommandView getCommand(long projectId, long commandId) {
        ControlCommandEntity entity = commandMapper.selectOne(Wrappers.lambdaQuery(ControlCommandEntity.class)
                .eq(ControlCommandEntity::getId, commandId)
                .eq(ControlCommandEntity::getProjectId, projectId));
        if (entity == null) {
            throw new BizException(ControlErrorCode.COMMAND_NOT_FOUND, "控制指令不存在");
        }
        return toView(entity);
    }

    private void recordRejected(long projectId, long userId, long commandId, CommandIntent intent,
            ValidationOutcome outcome, ControlErrorCode errorCode, String message) {
        try {
            ControlCommandEntity rejected = new ControlCommandEntity();
            rejected.setId(commandId);
            rejected.setProjectId(projectId);
            rejected.setPointId(intent.pointId());
            rejected.setEquipId(outcome.point() == null ? null : outcome.point().equipId());
            rejected.setGatewayId(outcome.point() == null ? null : outcome.point().gatewayId());
            rejected.setAction(intent.action());
            rejected.setTargetValue(intent.value());
            rejected.setSource(intent.source());
            rejected.setRequestedBy(userId);
            rejected.setStatus(CommandStatus.REJECTED);
            rejected.setRejectReason(errorCode.code() + " " + message);
            rejected.setReason(intent.reason());
            rejected.setTraceId(TraceId.current());
            rejected.setCreatedAt(toOffsetDateTime(Instant.now()));
            rejected.setUpdatedAt(toOffsetDateTime(Instant.now()));
            commandMapper.insert(rejected);
        } catch (RuntimeException ex) {
            // 审计记录失败不能覆盖真正的拒绝原因
            log.error("记录被拒绝的控制指令失败 cmdId={}", commandId, ex);
        }
    }

    private String envelope(long commandId, CommandIntent intent, ReadbackSpec readback, int priority,
            Instant expireAt) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("cmdId", commandId);
        body.put("pointId", intent.pointId());
        body.put("action", intent.action().name());
        if (intent.action() == CommandAction.WRITE) {
            body.put("value", intent.value());
        }
        body.put("priority", priority);
        body.put("expireAt", expireAt.toEpochMilli());
        Map<String, Object> readbackBody = new LinkedHashMap<>();
        readbackBody.put("delayMs", readback.delayMs());
        readbackBody.put("tolerance", readback.tolerance());
        readbackBody.put("timeoutMs", readback.timeoutMs());
        body.put("readback", readbackBody);

        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("v", 1);
        envelope.put("mid", MessageId.next());
        envelope.put("ts", System.currentTimeMillis());
        envelope.put("type", "cmd");
        envelope.put("body", body);
        try {
            return objectMapper.writeValueAsString(envelope);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("控制指令序列化失败", ex);
        }
    }

    private static int priority(ValidationOutcome outcome, ControlSettings settings, CommandSource source) {
        if (outcome.policy().bacnetPriority() != null) {
            return outcome.policy().bacnetPriority();
        }
        return settings.defaultPriority(source);
    }

    private static CommandStatus parseStatus(String status) {
        try {
            return CommandStatus.valueOf(status.trim().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw BizException.invalidArgument("status 不合法：" + status);
        }
    }

    private static void applySort(LambdaQueryWrapper<ControlCommandEntity> wrapper, PageParams params) {
        String field = params.sortField();
        if (field == null) {
            wrapper.orderByDesc(ControlCommandEntity::getCreatedAt);
            return;
        }
        boolean desc = params.descending();
        switch (field) {
            case "sentAt" -> wrapper.orderBy(true, desc, ControlCommandEntity::getSentAt);
            case "ackedAt" -> wrapper.orderBy(true, desc, ControlCommandEntity::getAckedAt);
            case "status" -> wrapper.orderBy(true, desc, ControlCommandEntity::getStatus);
            default -> wrapper.orderBy(true, desc, ControlCommandEntity::getCreatedAt);
        }
    }

    private static CommandView toView(ControlCommandEntity entity) {
        return new CommandView(
                entity.getId(),
                entity.getPointId(),
                entity.getEquipId(),
                entity.getTargetValue(),
                entity.getSource() == null ? null : entity.getSource().name(),
                entity.getRequestedBy() == null ? 0L : entity.getRequestedBy(),
                entity.getStatus() == null ? null : entity.getStatus().name(),
                entity.getRejectReason(),
                toInstant(entity.getSentAt()),
                toInstant(entity.getAckedAt()),
                entity.getReadbackValue(),
                toInstant(entity.getExpireAt()),
                entity.getTraceId(),
                entity.getReason());
    }

    private String valueJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("目标值序列化失败", ex);
        }
    }

    private static OffsetDateTime toOffsetDateTime(Instant instant) {
        return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
    }

    private static Instant toInstant(OffsetDateTime time) {
        return time == null ? null : time.toInstant();
    }
}
