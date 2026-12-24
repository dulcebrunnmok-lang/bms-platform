package com.bms.platform.control.app;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.bms.platform.control.domain.CommandStatus;
import com.bms.platform.control.infra.entity.ControlCommandEntity;
import com.bms.platform.control.infra.mapper.ControlCommandMapper;
import com.bms.platform.shared.tenant.TenantIgnore;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * 指令回执处理（mqtt-protocol.md 7.2、control-safety.md 第 5 节）。
 *
 * <p>RECEIVED / WRITTEN 只更新进度；CONFIRMED / FAILED 进入终态并释放点位锁。
 * 终态之后的重复回执直接忽略（MQTT QoS1 可能重复投递）。
 */
@Service
public class CommandAckService {

    private static final Logger log = LoggerFactory.getLogger(CommandAckService.class);

    private final ControlCommandMapper commandMapper;

    private final CommandLock commandLock;

    private final CommandStatusNotifier statusNotifier;

    private final ObjectMapper objectMapper;

    public CommandAckService(ControlCommandMapper commandMapper, CommandLock commandLock,
            CommandStatusNotifier statusNotifier, ObjectMapper objectMapper) {
        this.commandMapper = commandMapper;
        this.commandLock = commandLock;
        this.statusNotifier = statusNotifier;
        this.objectMapper = objectMapper;
    }

    /** 处理一条 {@code cmdAck} 消息；非回执消息忽略。 */
    public void handle(String payload) {
        JsonNode root;
        try {
            root = objectMapper.readTree(payload);
        } catch (Exception ex) {
            log.warn("忽略无法解析的 MQTT 消息：{}", ex.getMessage());
            return;
        }
        if (!"cmdAck".equals(root.path("type").asText())) {
            return;
        }
        JsonNode body = root.path("body");
        long commandId = body.path("cmdId").asLong(0L);
        if (commandId <= 0L) {
            log.warn("cmdAck 缺少 cmdId，已忽略");
            return;
        }
        String stage = body.path("stage").asText(null);
        String code = body.path("code").asText(null);
        String message = body.path("msg").isNull() ? null : body.path("msg").asText(null);
        Double readback = body.hasNonNull("readback") ? body.get("readback").asDouble() : null;
        TenantIgnore.run(() -> apply(commandId, stage, code, message, readback));
    }

    private void apply(long commandId, String stage, String code, String message, Double readback) {
        ControlCommandEntity entity = commandMapper.selectById(commandId);
        if (entity == null) {
            log.warn("cmdAck 引用了不存在的指令 cmdId={}", commandId);
            return;
        }
        if (entity.getStatus() == null || entity.getStatus().terminal()) {
            return;
        }
        if (stage == null) {
            return;
        }
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        switch (stage) {
            case "RECEIVED", "WRITTEN" -> commandMapper.update(null,
                    Wrappers.lambdaUpdate(ControlCommandEntity.class)
                            .eq(ControlCommandEntity::getId, commandId)
                            .in(ControlCommandEntity::getStatus, CommandStatus.PENDING, CommandStatus.SENT)
                            .set(ControlCommandEntity::getAckStage, stage)
                            .set(readback != null, ControlCommandEntity::getReadbackValue, readback)
                            .set(ControlCommandEntity::getUpdatedAt, now));
            case "CONFIRMED" -> complete(entity, CommandStatus.SUCCESS, null, readback, now);
            case "FAILED" -> complete(entity, CommandStatus.FAILED, failReason(code, message), readback, now);
            default -> log.warn("未知的 cmdAck stage={} cmdId={}", stage, commandId);
        }
    }

    private void complete(ControlCommandEntity entity, CommandStatus status, String rejectReason, Double readback,
            OffsetDateTime now) {
        int updated = commandMapper.update(null, Wrappers.lambdaUpdate(ControlCommandEntity.class)
                .eq(ControlCommandEntity::getId, entity.getId())
                .in(ControlCommandEntity::getStatus, CommandStatus.PENDING, CommandStatus.SENT)
                .set(ControlCommandEntity::getStatus, status)
                .set(ControlCommandEntity::getAckedAt, now)
                .set(ControlCommandEntity::getUpdatedAt, now)
                .set(readback != null, ControlCommandEntity::getReadbackValue, readback)
                .set(status == CommandStatus.FAILED, ControlCommandEntity::getRejectReason, rejectReason));
        if (updated > 0) {
            commandLock.unlock(entity.getProjectId(), entity.getPointId(), entity.getId());
            ControlCommandEntity latest = commandMapper.selectById(entity.getId());
            if (latest != null) {
                statusNotifier.notify(latest.getRequestedBy(), CommandViewMapper.toView(latest));
            }
        }
    }

    private static String failReason(String code, String message) {
        String prefix = code == null || code.isBlank() ? "FAILED" : code;
        return message == null || message.isBlank() ? prefix : prefix + " " + message;
    }
}
