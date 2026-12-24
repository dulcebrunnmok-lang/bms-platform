package com.bms.platform.control.infra.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.OffsetDateTime;

/**
 * 设备检修锁定（control-safety.md 9）：锁定期间该设备的全部点位拒绝写入。
 */
@TableName("control_maintenance_lock")
public class MaintenanceLockEntity {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long projectId;

    private Long equipId;

    private Long lockedBy;

    private String reason;

    private OffsetDateTime lockedAt;

    private OffsetDateTime expectedUnlockAt;

    private OffsetDateTime unlockedAt;

    private Long unlockedBy;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getProjectId() {
        return projectId;
    }

    public void setProjectId(Long projectId) {
        this.projectId = projectId;
    }

    public Long getEquipId() {
        return equipId;
    }

    public void setEquipId(Long equipId) {
        this.equipId = equipId;
    }

    public Long getLockedBy() {
        return lockedBy;
    }

    public void setLockedBy(Long lockedBy) {
        this.lockedBy = lockedBy;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }

    public OffsetDateTime getLockedAt() {
        return lockedAt;
    }

    public void setLockedAt(OffsetDateTime lockedAt) {
        this.lockedAt = lockedAt;
    }

    public OffsetDateTime getExpectedUnlockAt() {
        return expectedUnlockAt;
    }

    public void setExpectedUnlockAt(OffsetDateTime expectedUnlockAt) {
        this.expectedUnlockAt = expectedUnlockAt;
    }

    public OffsetDateTime getUnlockedAt() {
        return unlockedAt;
    }

    public void setUnlockedAt(OffsetDateTime unlockedAt) {
        this.unlockedAt = unlockedAt;
    }

    public Long getUnlockedBy() {
        return unlockedBy;
    }

    public void setUnlockedBy(Long unlockedBy) {
        this.unlockedBy = unlockedBy;
    }
}
