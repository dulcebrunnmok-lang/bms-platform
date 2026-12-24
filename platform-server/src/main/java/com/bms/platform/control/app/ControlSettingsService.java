package com.bms.platform.control.app;

import com.bms.platform.control.domain.ControlSettings;
import com.bms.platform.control.infra.entity.ControlSettingsEntity;
import com.bms.platform.control.infra.mapper.ControlSettingsMapper;
import com.bms.platform.iam.api.AuditTrail;
import com.bms.platform.shared.error.BizException;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.stereotype.Service;

/**
 * 项目控制设置（GET/PUT /control/settings）。
 *
 * <p>总开关的 L3 二次确认由前端完成（T32），后端记录审计并校验修改权限。
 */
@Service
public class ControlSettingsService {

    private static final int MIN_LIMIT = 1;

    private static final int MAX_LIMIT = 1000;

    private final ControlSettingsMapper settingsMapper;

    private final AuditTrail auditTrail;

    public ControlSettingsService(ControlSettingsMapper settingsMapper, AuditTrail auditTrail) {
        this.settingsMapper = settingsMapper;
        this.auditTrail = auditTrail;
    }

    /** 读取项目设置；从未配置过时返回默认值。 */
    public ControlSettings get(long projectId) {
        ControlSettingsEntity entity = settingsMapper.selectById(projectId);
        if (entity == null) {
            return ControlSettings.defaults();
        }
        return new ControlSettings(
                !Boolean.FALSE.equals(entity.getEnabled()),
                orDefault(entity.getMaxCommandsPerUserPerMinute(), 30),
                orDefault(entity.getMaxCommandsPerProjectPerSecond(), 20),
                orDefault(entity.getDefaultBacnetPriorityUi(), 8),
                orDefault(entity.getDefaultBacnetPrioritySchedule(), 12),
                orDefault(entity.getDefaultBacnetPriorityRule(), 14));
    }

    /** 修改设置；返回保存后的值。 */
    public ControlSettings update(long projectId, long userId, ControlSettings settings) {
        validate(settings);
        ControlSettingsEntity entity = settingsMapper.selectById(projectId);
        boolean created = entity == null;
        ControlSettings before = get(projectId);
        if (created) {
            entity = new ControlSettingsEntity();
            entity.setProjectId(projectId);
        }
        entity.setEnabled(settings.enabled());
        entity.setMaxCommandsPerUserPerMinute(settings.maxCommandsPerUserPerMinute());
        entity.setMaxCommandsPerProjectPerSecond(settings.maxCommandsPerProjectPerSecond());
        entity.setDefaultBacnetPriorityUi(settings.defaultBacnetPriorityUi());
        entity.setDefaultBacnetPrioritySchedule(settings.defaultBacnetPrioritySchedule());
        entity.setDefaultBacnetPriorityRule(settings.defaultBacnetPriorityRule());
        entity.setUpdatedAt(OffsetDateTime.now(ZoneOffset.UTC));
        entity.setUpdatedBy(userId);
        if (created) {
            settingsMapper.insert(entity);
        } else {
            settingsMapper.updateById(entity);
        }
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("enabled", Map.of("before", before.enabled(), "after", settings.enabled()));
        detail.put("maxCommandsPerUserPerMinute", settings.maxCommandsPerUserPerMinute());
        detail.put("maxCommandsPerProjectPerSecond", settings.maxCommandsPerProjectPerSecond());
        auditTrail.record("ctl:setting:update", "PUT /api/v1/control/settings", detail);
        return get(projectId);
    }

    private static void validate(ControlSettings settings) {
        requireLimit(settings.maxCommandsPerUserPerMinute(), "maxCommandsPerUserPerMinute");
        requireLimit(settings.maxCommandsPerProjectPerSecond(), "maxCommandsPerProjectPerSecond");
        requirePriority(settings.defaultBacnetPriorityUi(), "defaultBacnetPriorityUi");
        requirePriority(settings.defaultBacnetPrioritySchedule(), "defaultBacnetPrioritySchedule");
        requirePriority(settings.defaultBacnetPriorityRule(), "defaultBacnetPriorityRule");
    }

    private static void requireLimit(int value, String field) {
        if (value < MIN_LIMIT || value > MAX_LIMIT) {
            throw BizException.invalidArgument(field + " 必须在 " + MIN_LIMIT + "~" + MAX_LIMIT + " 之间");
        }
    }

    /** 平台永远不允许 BACnet 优先级 1~7（control-safety.md 6.1）。 */
    private static void requirePriority(int value, String field) {
        if (value < 8 || value > 16) {
            throw BizException.invalidArgument(field + " 必须在 8~16 之间");
        }
    }

    private static int orDefault(Integer value, int fallback) {
        return value == null ? fallback : value;
    }
}
