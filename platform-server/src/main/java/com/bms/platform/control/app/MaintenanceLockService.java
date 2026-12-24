package com.bms.platform.control.app;

import com.bms.platform.control.infra.entity.MaintenanceLockEntity;
import com.bms.platform.control.infra.mapper.MaintenanceLockMapper;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import org.springframework.stereotype.Service;

/**
 * 设备检修锁定（control-safety.md 9）：锁定期间该设备下全部点位拒绝写入。
 */
@Service
public class MaintenanceLockService {

    private final MaintenanceLockMapper maintenanceLockMapper;

    public MaintenanceLockService(MaintenanceLockMapper maintenanceLockMapper) {
        this.maintenanceLockMapper = maintenanceLockMapper;
    }

    /** 点位所属设备是否处于有效锁定中；没有设备时不可能被锁定。 */
    public boolean isLocked(long projectId, Long equipId) {
        if (equipId == null) {
            return false;
        }
        MaintenanceLockEntity lock = maintenanceLockMapper.selectActive(projectId, equipId,
                OffsetDateTime.now(ZoneOffset.UTC));
        return lock != null;
    }

    /** 新增检修锁定，必须填写锁定人与预计解锁时间。 */
    public MaintenanceLockEntity lock(long projectId, long equipId, long lockedBy, String reason,
            OffsetDateTime expectedUnlockAt) {
        MaintenanceLockEntity entity = new MaintenanceLockEntity();
        entity.setProjectId(projectId);
        entity.setEquipId(equipId);
        entity.setLockedBy(lockedBy);
        entity.setReason(reason);
        entity.setLockedAt(OffsetDateTime.now(ZoneOffset.UTC));
        entity.setExpectedUnlockAt(expectedUnlockAt);
        maintenanceLockMapper.insert(entity);
        return entity;
    }

    /** 解除检修锁定。 */
    public void unlock(long lockId, long unlockedBy) {
        MaintenanceLockEntity entity = maintenanceLockMapper.selectById(lockId);
        if (entity == null || entity.getUnlockedAt() != null) {
            return;
        }
        entity.setUnlockedAt(OffsetDateTime.now(ZoneOffset.UTC));
        entity.setUnlockedBy(unlockedBy);
        maintenanceLockMapper.updateById(entity);
    }
}
