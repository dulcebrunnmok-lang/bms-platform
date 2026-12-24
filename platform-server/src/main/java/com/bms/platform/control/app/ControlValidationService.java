package com.bms.platform.control.app;

import com.bms.platform.asset.api.ControlPointLookup;
import com.bms.platform.asset.api.ControlPointRef;
import com.bms.platform.control.api.ControlErrorCode;
import com.bms.platform.control.app.view.ValidationOutcome;
import com.bms.platform.control.domain.CommandAction;
import com.bms.platform.control.domain.CommandSource;
import com.bms.platform.control.domain.ControlLevel;
import com.bms.platform.control.domain.ControlSettings;
import com.bms.platform.control.domain.ControlValidation;
import com.bms.platform.control.domain.Interlock;
import com.bms.platform.control.domain.InterlockExpression;
import com.bms.platform.control.domain.RateLimits;
import com.bms.platform.control.domain.ValidationCheck;
import com.bms.platform.control.domain.ValueRules;
import com.bms.platform.control.domain.WritePolicy;
import com.bms.platform.realtime.api.CurrentValue;
import com.bms.platform.realtime.api.CurrentValueLookup;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * 控制校验流水线（control-safety.md 第 4 节）：按 1~11 步顺序执行，遇失败即停止。
 *
 * <p>预校验（prepare）执行第 1~10 步且只做“查看”式检查（限频 peek、锁查询）；
 * 正式下发（execute）额外执行第 11 步，并在第 9、10 步真正计数与加锁。
 */
@Service
public class ControlValidationService {

    private static final String CHECK_SETTINGS = "项目控制总开关";

    private static final String CHECK_POINT = "点位可写";

    private static final String CHECK_SOURCE = "指令来源";

    private static final String CHECK_PERMISSION = "操作权限";

    private static final String CHECK_MAINTENANCE = "检修锁定";

    private static final String CHECK_VALUE = "目标值";

    private static final String CHECK_GATEWAY = "网关在线与配置";

    private static final String CHECK_INTERLOCK = "互锁条件";

    private static final String CHECK_RATE = "限频";

    private static final String CHECK_BUSY = "点位互斥";

    private static final String CHECK_CONFIRM = "二次确认";

    private final ControlSettingsService settingsService;

    private final ControlPointLookup pointLookup;

    private final ControlAccessGuard accessGuard;

    private final MaintenanceLockService maintenanceLockService;

    private final GatewayStatusLookup gatewayStatusLookup;

    private final CurrentValueLookup currentValueLookup;

    private final CommandRateLimiter rateLimiter;

    private final CommandLock commandLock;

    private final ConfirmTokenStore confirmTokenStore;

    private final ObjectMapper objectMapper;

    private final Duration lockTtl;

    public ControlValidationService(ControlSettingsService settingsService, ControlPointLookup pointLookup,
            ControlAccessGuard accessGuard, MaintenanceLockService maintenanceLockService,
            GatewayStatusLookup gatewayStatusLookup, CurrentValueLookup currentValueLookup,
            CommandRateLimiter rateLimiter, CommandLock commandLock, ConfirmTokenStore confirmTokenStore,
            ObjectMapper objectMapper, @Value("${bms.control.point-lock-ttl:60s}") Duration lockTtl) {
        this.settingsService = settingsService;
        this.pointLookup = pointLookup;
        this.accessGuard = accessGuard;
        this.maintenanceLockService = maintenanceLockService;
        this.gatewayStatusLookup = gatewayStatusLookup;
        this.currentValueLookup = currentValueLookup;
        this.rateLimiter = rateLimiter;
        this.commandLock = commandLock;
        this.confirmTokenStore = confirmTokenStore;
        this.objectMapper = objectMapper;
        this.lockTtl = lockTtl;
    }

    /**
     * 执行校验流水线。
     *
     * @param execute   是否正式下发（false = 预校验）
     * @param commandId 指令 ID（execute 时用于点位锁的值；预校验传 0）
     */
    public ValidationOutcome validate(boolean execute, long projectId, long userId, long commandId,
            CommandIntent intent) {
        List<ValidationCheck> checks = new ArrayList<>(11);
        ControlSettings settings = settingsService.get(projectId);
        if (!settings.enabled()) {
            checks.add(ValidationCheck.fail(1, CHECK_SETTINGS, ControlErrorCode.CONTROL_DISABLED.code(),
                    "项目控制总开关已关闭，所有控制指令（含日程、场景、规则）都会被拒绝"));
            return outcome(ControlLevel.L3, checks, null, settings, WritePolicy.parse(null), false);
        }
        checks.add(ValidationCheck.pass(1, CHECK_SETTINGS));

        ControlPointRef point = pointLookup.find(projectId, intent.pointId()).orElse(null);
        if (point == null) {
            checks.add(ValidationCheck.fail(2, CHECK_POINT, ControlErrorCode.POINT_NOT_WRITABLE.code(),
                    "点位不存在或不属于当前项目"));
            return outcome(ControlLevel.L3, checks, null, settings, WritePolicy.parse(null), false);
        }
        WritePolicy policy = WritePolicy.parse(point.writePolicy());
        if (!point.writable() || !point.enabled()) {
            checks.add(ValidationCheck.fail(2, CHECK_POINT, ControlErrorCode.POINT_NOT_WRITABLE.code(),
                    "点位未开启可写或已停用，禁止下发控制指令（包括管理员）"));
            return outcome(policy.level(), checks, point, settings, policy, false);
        }
        checks.add(ValidationCheck.pass(2, CHECK_POINT));

        // 第 3 步：来源与分级渠道限制；一期 AI 一律不允许直接下发（control-safety 8.2）
        if (intent.source() == CommandSource.AI) {
            checks.add(ValidationCheck.fail(3, CHECK_SOURCE, ControlErrorCode.SOURCE_NOT_ALLOWED.code(),
                    "一期 AI 只能产生建议，不允许直接下发控制指令"));
            return outcome(policy.level(), checks, point, settings, policy, false);
        }
        if (!policy.allowsSource(intent.source())) {
            checks.add(ValidationCheck.fail(3, CHECK_SOURCE, ControlErrorCode.SOURCE_NOT_ALLOWED.code(),
                    "该点位不允许来源 " + intent.source() + " 的指令"));
            return outcome(policy.level(), checks, point, settings, policy, false);
        }
        checks.add(ValidationCheck.pass(3, CHECK_SOURCE));

        // 第 4 步：数据权限（功能权限由 @PreAuthorize 保证）
        if (!accessGuard.canControlPoint(userId, projectId, point.spaceId())) {
            checks.add(ValidationCheck.fail(4, CHECK_PERMISSION, ControlErrorCode.COMMAND_FORBIDDEN.code(),
                    "点位不在当前用户的数据权限范围内"));
            return outcome(policy.level(), checks, point, settings, policy, false);
        }
        checks.add(ValidationCheck.pass(4, CHECK_PERMISSION));

        // 第 5 步：设备检修锁定
        if (maintenanceLockService.isLocked(projectId, point.equipId())) {
            checks.add(ValidationCheck.fail(5, CHECK_MAINTENANCE, ControlErrorCode.EQUIPMENT_LOCKED.code(),
                    "设备处于检修锁定状态，禁止写入"));
            return outcome(policy.level(), checks, point, settings, policy, false);
        }
        checks.add(ValidationCheck.pass(5, CHECK_MAINTENANCE));

        // 第 6 步：目标值
        if (intent.action() == CommandAction.WRITE) {
            Optional<String> invalid = ValueRules.check(policy, point.valueType(), intent.value());
            if (invalid.isPresent()) {
                checks.add(ValidationCheck.fail(6, CHECK_VALUE, ControlErrorCode.VALUE_INVALID.code(),
                        invalid.get()));
                return outcome(policy.level(), checks, point, settings, policy, false);
            }
        }
        checks.add(ValidationCheck.pass(6, CHECK_VALUE));

        // 第 7 步：网关在线且已生效最新配置
        Optional<String> gatewayProblem = gatewayProblem(point);
        if (gatewayProblem.isPresent()) {
            checks.add(ValidationCheck.fail(7, CHECK_GATEWAY, ControlErrorCode.GATEWAY_NOT_READY.code(),
                    gatewayProblem.get()));
            return outcome(policy.level(), checks, point, settings, policy, false);
        }
        checks.add(ValidationCheck.pass(7, CHECK_GATEWAY));

        // 第 8 步：互锁
        Optional<String> interlockProblem = interlockProblem(policy);
        if (interlockProblem.isPresent()) {
            checks.add(ValidationCheck.fail(8, CHECK_INTERLOCK, ControlErrorCode.INTERLOCK_UNSATISFIED.code(),
                    interlockProblem.get()));
            return outcome(policy.level(), checks, point, settings, policy, false);
        }
        checks.add(ValidationCheck.pass(8, CHECK_INTERLOCK));

        // 第 9 步：限频
        RateLimits limits = new RateLimits(settings.maxCommandsPerUserPerMinute(),
                settings.maxCommandsPerProjectPerSecond());
        RateLimitDecision rate = execute
                ? rateLimiter.acquire(projectId, userId, point.id(), policy.minIntervalS(), limits)
                : rateLimiter.peek(projectId, userId, point.id(), policy.minIntervalS(), limits);
        if (!rate.allowed()) {
            checks.add(ValidationCheck.fail(9, CHECK_RATE, ControlErrorCode.RATE_LIMITED.code(), rate.message()));
            return outcome(policy.level(), checks, point, settings, policy, false);
        }
        checks.add(ValidationCheck.pass(9, CHECK_RATE));

        // 第 10 步：同一点位互斥
        boolean lockHeld = false;
        if (execute) {
            if (!commandLock.tryLock(projectId, point.id(), commandId, lockTtl)) {
                checks.add(ValidationCheck.fail(10, CHECK_BUSY, ControlErrorCode.POINT_BUSY.code(),
                        "同一点位已有正在执行的指令，请稍后再试"));
                return outcome(policy.level(), checks, point, settings, policy, false);
            }
            lockHeld = true;
        } else if (commandLock.isLocked(projectId, point.id())) {
            checks.add(ValidationCheck.fail(10, CHECK_BUSY, ControlErrorCode.POINT_BUSY.code(),
                    "同一点位已有正在执行的指令，请稍后再试"));
            return outcome(policy.level(), checks, point, settings, policy, false);
        }
        checks.add(ValidationCheck.pass(10, CHECK_BUSY));

        if (!execute) {
            return outcome(policy.level(), checks, point, settings, policy, false);
        }

        // 第 11 步：L3 原因与二次确认令牌
        if (policy.requiresReason() && (intent.reason() == null || intent.reason().isBlank())) {
            checks.add(ValidationCheck.fail(11, CHECK_CONFIRM, ControlErrorCode.CONFIRM_INVALID.code(),
                    "该点位为 L3 级别，必须填写操作原因"));
            return outcome(policy.level(), checks, point, settings, policy, lockHeld);
        }
        if (policy.requiresConfirm()) {
            Optional<String> confirmProblem = confirmProblem(projectId, userId, intent);
            if (confirmProblem.isPresent()) {
                checks.add(ValidationCheck.fail(11, CHECK_CONFIRM, ControlErrorCode.CONFIRM_INVALID.code(),
                        confirmProblem.get()));
                return outcome(policy.level(), checks, point, settings, policy, lockHeld);
            }
        }
        checks.add(ValidationCheck.pass(11, CHECK_CONFIRM));
        return outcome(policy.level(), checks, point, settings, policy, lockHeld);
    }

    private static ValidationOutcome outcome(ControlLevel level, List<ValidationCheck> checks, ControlPointRef point,
            ControlSettings settings, WritePolicy policy, boolean lockHeld) {
        return new ValidationOutcome(new ControlValidation(level, checks), point, settings, policy, lockHeld);
    }

    private Optional<String> gatewayProblem(ControlPointRef point) {
        if (point.gatewayId() == null) {
            return Optional.of("点位未绑定采集网关，无法下发控制指令");
        }
        if (!point.gatewayEnabled()) {
            return Optional.of("所属网关已停用");
        }
        if (!gatewayStatusLookup.isOnline(point.gatewayId())) {
            return Optional.of("所属网关离线，指令不会缓存，请等网关恢复后重新操作");
        }
        if (point.gatewayConfigVersion() != point.gatewayAppliedConfigVersion()) {
            return Optional.of("网关尚未生效最新配置版本（配置 "
                    + point.gatewayConfigVersion() + "，已生效 " + point.gatewayAppliedConfigVersion() + "）");
        }
        return Optional.empty();
    }

    private Optional<String> interlockProblem(WritePolicy policy) {
        if (policy.interlocks().isEmpty()) {
            return Optional.empty();
        }
        Set<Long> references = policy.interlockReferences();
        Map<Long, CurrentValue> values = references.isEmpty() ? Map.of() : currentValueLookup.read(references);
        Map<Long, Double> usable = new HashMap<>(values.size() * 2);
        values.forEach((pointId, value) -> {
            if (value.usable()) {
                usable.put(pointId, value.value());
            }
        });
        for (Interlock interlock : policy.interlocks()) {
            boolean satisfied = InterlockExpression.satisfied(interlock.expression(), usable::get);
            if (!satisfied) {
                return Optional.of(interlock.message());
            }
        }
        return Optional.empty();
    }

    private Optional<String> confirmProblem(long projectId, long userId, CommandIntent intent) {
        if (intent.confirmToken() == null || intent.confirmToken().isBlank()) {
            return Optional.of("该点位需要二次确认，缺少 confirmToken");
        }
        Optional<ConfirmTokenPayload> payload = confirmTokenStore.consume(intent.confirmToken().trim());
        if (payload.isEmpty()) {
            return Optional.of("confirmToken 无效、已过期或已被使用");
        }
        ConfirmTokenPayload token = payload.get();
        if (token.projectId() != projectId || token.userId() != userId || token.pointId() != intent.pointId()
                || !token.action().equalsIgnoreCase(intent.action().name())
                || !token.valueJson().equals(valueJson(intent.value()))
                || token.expiresAt().isBefore(Instant.now())) {
            return Optional.of("confirmToken 与本次请求的点位或目标值不一致");
        }
        return Optional.empty();
    }

    private String valueJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            return "null";
        }
    }
}
