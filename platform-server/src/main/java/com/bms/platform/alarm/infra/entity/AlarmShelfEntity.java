package com.bms.platform.alarm.infra.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.bms.platform.shared.mybatis.JsonbTypeHandler;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * 告警屏蔽（检修期间按点位或设备抑制告警，到期自动解除）。
 */
@TableName(value = "alarm_shelf", autoResultMap = true)
public class AlarmShelfEntity {

    @TableId(type = IdType.INPUT)
    private Long id;

    private Long projectId;

    @TableField(typeHandler = JsonbTypeHandler.class)
    private List<Object> pointIds;

    @TableField(typeHandler = JsonbTypeHandler.class)
    private List<Object> equipIds;

    private String reason;

    private OffsetDateTime beginsAt;

    private OffsetDateTime endsAt;

    private Long createdBy;

    private OffsetDateTime createdAt;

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

    public List<Object> getPointIds() {
        return pointIds;
    }

    public void setPointIds(List<Object> pointIds) {
        this.pointIds = pointIds;
    }

    public List<Object> getEquipIds() {
        return equipIds;
    }

    public void setEquipIds(List<Object> equipIds) {
        this.equipIds = equipIds;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }

    public OffsetDateTime getBeginsAt() {
        return beginsAt;
    }

    public void setBeginsAt(OffsetDateTime beginsAt) {
        this.beginsAt = beginsAt;
    }

    public OffsetDateTime getEndsAt() {
        return endsAt;
    }

    public void setEndsAt(OffsetDateTime endsAt) {
        this.endsAt = endsAt;
    }

    public Long getCreatedBy() {
        return createdBy;
    }

    public void setCreatedBy(Long createdBy) {
        this.createdBy = createdBy;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(OffsetDateTime createdAt) {
        this.createdAt = createdAt;
    }
}
