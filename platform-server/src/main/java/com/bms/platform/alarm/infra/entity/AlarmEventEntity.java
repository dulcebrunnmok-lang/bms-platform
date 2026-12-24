package com.bms.platform.alarm.infra.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.bms.platform.alarm.domain.AlarmStatus;
import java.time.OffsetDateTime;

/**
 * 告警事件（domain-model 9.2）：只允许插入与生命周期流转，不删除。
 *
 * <p>{@code ruleId = 0} 表示平台内置的“网关离线”告警。
 */
@TableName("alarm_event")
public class AlarmEventEntity {

    @TableId(type = IdType.INPUT)
    private Long id;

    private Long projectId;

    private Long ruleId;

    private Long pointId;

    private Long equipId;

    private Long spaceId;

    private Long gatewayId;

    private Integer level;

    private AlarmStatus status;

    private Double triggerValue;

    private OffsetDateTime triggeredAt;

    private OffsetDateTime clearedAt;

    private OffsetDateTime ackedAt;

    private Long ackedBy;

    private OffsetDateTime closedAt;

    private Long closedBy;

    private Long suppressedBy;

    private Integer occurrenceCount;

    private String source;

    private String note;

    private String ackNote;

    private String ruleName;

    private String pointName;

    /** 产生告警时使用的通知策略（规则上的配置快照）。 */
    private Long notifyPolicyId;

    /** 已升级通知的时间；为空表示尚未升级。 */
    private OffsetDateTime escalatedAt;

    /** 最近一次通知时间。 */
    private OffsetDateTime lastNotifiedAt;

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

    public Long getRuleId() {
        return ruleId;
    }

    public void setRuleId(Long ruleId) {
        this.ruleId = ruleId;
    }

    public Long getPointId() {
        return pointId;
    }

    public void setPointId(Long pointId) {
        this.pointId = pointId;
    }

    public Long getEquipId() {
        return equipId;
    }

    public void setEquipId(Long equipId) {
        this.equipId = equipId;
    }

    public Long getSpaceId() {
        return spaceId;
    }

    public void setSpaceId(Long spaceId) {
        this.spaceId = spaceId;
    }

    public Long getGatewayId() {
        return gatewayId;
    }

    public void setGatewayId(Long gatewayId) {
        this.gatewayId = gatewayId;
    }

    public Integer getLevel() {
        return level;
    }

    public void setLevel(Integer level) {
        this.level = level;
    }

    public AlarmStatus getStatus() {
        return status;
    }

    public void setStatus(AlarmStatus status) {
        this.status = status;
    }

    public Double getTriggerValue() {
        return triggerValue;
    }

    public void setTriggerValue(Double triggerValue) {
        this.triggerValue = triggerValue;
    }

    public OffsetDateTime getTriggeredAt() {
        return triggeredAt;
    }

    public void setTriggeredAt(OffsetDateTime triggeredAt) {
        this.triggeredAt = triggeredAt;
    }

    public OffsetDateTime getClearedAt() {
        return clearedAt;
    }

    public void setClearedAt(OffsetDateTime clearedAt) {
        this.clearedAt = clearedAt;
    }

    public OffsetDateTime getAckedAt() {
        return ackedAt;
    }

    public void setAckedAt(OffsetDateTime ackedAt) {
        this.ackedAt = ackedAt;
    }

    public Long getAckedBy() {
        return ackedBy;
    }

    public void setAckedBy(Long ackedBy) {
        this.ackedBy = ackedBy;
    }

    public OffsetDateTime getClosedAt() {
        return closedAt;
    }

    public void setClosedAt(OffsetDateTime closedAt) {
        this.closedAt = closedAt;
    }

    public Long getClosedBy() {
        return closedBy;
    }

    public void setClosedBy(Long closedBy) {
        this.closedBy = closedBy;
    }

    public Long getSuppressedBy() {
        return suppressedBy;
    }

    public void setSuppressedBy(Long suppressedBy) {
        this.suppressedBy = suppressedBy;
    }

    public Integer getOccurrenceCount() {
        return occurrenceCount;
    }

    public void setOccurrenceCount(Integer occurrenceCount) {
        this.occurrenceCount = occurrenceCount;
    }

    public String getSource() {
        return source;
    }

    public void setSource(String source) {
        this.source = source;
    }

    public String getNote() {
        return note;
    }

    public void setNote(String note) {
        this.note = note;
    }

    public String getAckNote() {
        return ackNote;
    }

    public void setAckNote(String ackNote) {
        this.ackNote = ackNote;
    }

    public String getRuleName() {
        return ruleName;
    }

    public void setRuleName(String ruleName) {
        this.ruleName = ruleName;
    }

    public String getPointName() {
        return pointName;
    }

    public void setPointName(String pointName) {
        this.pointName = pointName;
    }

    public Long getNotifyPolicyId() {
        return notifyPolicyId;
    }

    public void setNotifyPolicyId(Long notifyPolicyId) {
        this.notifyPolicyId = notifyPolicyId;
    }

    public OffsetDateTime getEscalatedAt() {
        return escalatedAt;
    }

    public void setEscalatedAt(OffsetDateTime escalatedAt) {
        this.escalatedAt = escalatedAt;
    }

    public OffsetDateTime getLastNotifiedAt() {
        return lastNotifiedAt;
    }

    public void setLastNotifiedAt(OffsetDateTime lastNotifiedAt) {
        this.lastNotifiedAt = lastNotifiedAt;
    }
}
