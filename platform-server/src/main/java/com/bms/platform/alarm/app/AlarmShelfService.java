package com.bms.platform.alarm.app;

import com.bms.platform.alarm.app.view.AlarmShelfView;
import com.bms.platform.alarm.api.AlarmErrorCode;
import com.bms.platform.alarm.infra.entity.AlarmShelfEntity;
import com.bms.platform.alarm.infra.mapper.AlarmShelfMapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.bms.platform.iam.api.AuditTrail;
import com.bms.platform.shared.error.BizException;
import com.bms.platform.shared.id.SnowflakeIdGenerator;
import com.bms.platform.shared.tenant.TenantIgnore;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 告警屏蔽：检修期间按点位或设备抑制告警，到期自动解除（domain-model 9.2）。
 */
@Service
public class AlarmShelfService {

    private final AlarmShelfMapper shelfMapper;

    private final SnowflakeIdGenerator idGenerator;

    private final AuditTrail auditTrail;

    public AlarmShelfService(AlarmShelfMapper shelfMapper, SnowflakeIdGenerator idGenerator,
            AuditTrail auditTrail) {
        this.shelfMapper = shelfMapper;
        this.idGenerator = idGenerator;
        this.auditTrail = auditTrail;
    }

    public List<AlarmShelfView> list(long projectId, Boolean activeOnly) {
        var wrapper = Wrappers.lambdaQuery(AlarmShelfEntity.class)
                .eq(AlarmShelfEntity::getProjectId, projectId);
        if (Boolean.TRUE.equals(activeOnly)) {
            OffsetDateTime now = OffsetDateTime.now();
            wrapper.le(AlarmShelfEntity::getBeginsAt, now).ge(AlarmShelfEntity::getEndsAt, now);
        }
        wrapper.orderByDesc(AlarmShelfEntity::getBeginsAt);
        return TenantIgnore.call(() -> shelfMapper.selectList(wrapper)).stream()
                .map(AlarmShelfService::toView).toList();
    }

    @Transactional
    public AlarmShelfView create(long projectId, long userId, ShelfUpsertCommand command) {
        if (command.reason() == null || command.reason().isBlank() || command.reason().length() > 500) {
            throw invalid("屏蔽原因不能为空且不超过 500 字");
        }
        if (command.beginsAt() == null || command.endsAt() == null
                || !command.endsAt().isAfter(command.beginsAt())) {
            throw invalid("结束时间必须晚于开始时间");
        }
        boolean hasPoints = command.pointIds() != null && !command.pointIds().isEmpty();
        boolean hasEquips = command.equipIds() != null && !command.equipIds().isEmpty();
        if (!hasPoints && !hasEquips) {
            throw invalid("必须指定要屏蔽的点位或设备");
        }
        AlarmShelfEntity entity = new AlarmShelfEntity();
        entity.setId(idGenerator.nextId());
        entity.setProjectId(projectId);
        entity.setPointIds(command.pointIds() == null ? List.of() : new ArrayList<>(command.pointIds()));
        entity.setEquipIds(command.equipIds() == null ? List.of() : new ArrayList<>(command.equipIds()));
        entity.setReason(command.reason().trim());
        entity.setBeginsAt(command.beginsAt());
        entity.setEndsAt(command.endsAt());
        entity.setCreatedBy(userId);
        entity.setCreatedAt(OffsetDateTime.now());
        shelfMapper.insert(entity);
        auditTrail.record("alm:shelf:create", "POST /api/v1/alarm-shelves",
                Map.of("shelfId", entity.getId(), "reason", entity.getReason()));
        return toView(entity);
    }

    @Transactional
    public void delete(long projectId, long userId, long id) {
        AlarmShelfEntity entity = TenantIgnore.call(() -> shelfMapper.selectOne(
                Wrappers.lambdaQuery(AlarmShelfEntity.class)
                        .eq(AlarmShelfEntity::getId, id)
                        .eq(AlarmShelfEntity::getProjectId, projectId)));
        if (entity == null) {
            throw new BizException(AlarmErrorCode.SHELF_NOT_FOUND, "告警屏蔽不存在");
        }
        shelfMapper.deleteById(id);
        auditTrail.record("alm:shelf:delete", "DELETE /api/v1/alarm-shelves/" + id, Map.of("shelfId", id));
    }

    /** 判断某点位当前是否被屏蔽（引擎产生告警前检查）。 */
    public boolean isShelved(long projectId, Long pointId, Long equipId, OffsetDateTime now) {
        if (pointId == null && equipId == null) {
            return false;
        }
        List<AlarmShelfEntity> shelves = TenantIgnore.call(() -> shelfMapper.selectList(
                Wrappers.lambdaQuery(AlarmShelfEntity.class)
                        .eq(AlarmShelfEntity::getProjectId, projectId)
                        .le(AlarmShelfEntity::getBeginsAt, now)
                        .ge(AlarmShelfEntity::getEndsAt, now)));
        for (AlarmShelfEntity shelf : shelves) {
            if (contains(shelf.getPointIds(), pointId) || contains(shelf.getEquipIds(), equipId)) {
                return true;
            }
        }
        return false;
    }

    private static boolean contains(List<Object> ids, Long id) {
        if (ids == null || id == null) {
            return false;
        }
        for (Object raw : ids) {
            if (raw != null && String.valueOf(id).equals(String.valueOf(raw))) {
                return true;
            }
        }
        return false;
    }

    private static AlarmShelfView toView(AlarmShelfEntity entity) {
        return new AlarmShelfView(entity.getId(), entity.getProjectId(),
                toLongList(entity.getPointIds()), toLongList(entity.getEquipIds()), entity.getReason(),
                entity.getBeginsAt(), entity.getEndsAt(), entity.getCreatedBy(), entity.getCreatedAt());
    }

    private static List<Long> toLongList(List<Object> raw) {
        if (raw == null) {
            return List.of();
        }
        List<Long> ids = new ArrayList<>(raw.size());
        for (Object value : raw) {
            if (value != null) {
                ids.add(Long.valueOf(String.valueOf(value)));
            }
        }
        return ids;
    }

    private static BizException invalid(String message) {
        return new BizException(AlarmErrorCode.SHELF_INVALID, message);
    }
}
