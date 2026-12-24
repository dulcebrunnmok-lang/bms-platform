package com.bms.platform.control.infra.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.bms.platform.control.domain.CommandAction;
import com.bms.platform.control.domain.CommandSource;
import com.bms.platform.control.domain.CommandStatus;
import com.bms.platform.shared.mybatis.JsonbTypeHandler;
import java.time.OffsetDateTime;

/**
 * 控制指令（domain-model 9.3）：{@code id} 同时作为 MQTT 的 {@code cmdId}。
 *
 * <p>只允许插入与状态流转，不允许修改目标值和删除（control-safety.md 9）。
 */
@TableName(value = "control_command", autoResultMap = true)
public class ControlCommandEntity {

    @TableId(type = IdType.INPUT)
    private Long id;

    private Long projectId;

    private Long pointId;

    private Long equipId;

    private Long gatewayId;

    private CommandAction action;

    @TableField(typeHandler = JsonbTypeHandler.class)
    private Object targetValue;

    private CommandSource source;

    private Long requestedBy;

    private CommandStatus status;

    private String rejectReason;

    private String reason;

    private String ackStage;

    private OffsetDateTime sentAt;

    private OffsetDateTime ackedAt;

    private Double readbackValue;

    private OffsetDateTime expireAt;

    /** expireAt + 回读超时时间：超过该时间仍未收到最终回执则进入 TIMEOUT。 */
    private OffsetDateTime timeoutAt;

    private String traceId;

    private OffsetDateTime createdAt;

    private OffsetDateTime updatedAt;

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

    public Long getGatewayId() {
        return gatewayId;
    }

    public void setGatewayId(Long gatewayId) {
        this.gatewayId = gatewayId;
    }

    public CommandAction getAction() {
        return action;
    }

    public void setAction(CommandAction action) {
        this.action = action;
    }

    public Object getTargetValue() {
        return targetValue;
    }

    public void setTargetValue(Object targetValue) {
        this.targetValue = targetValue;
    }

    public CommandSource getSource() {
        return source;
    }

    public void setSource(CommandSource source) {
        this.source = source;
    }

    public Long getRequestedBy() {
        return requestedBy;
    }

    public void setRequestedBy(Long requestedBy) {
        this.requestedBy = requestedBy;
    }

    public CommandStatus getStatus() {
        return status;
    }

    public void setStatus(CommandStatus status) {
        this.status = status;
    }

    public String getRejectReason() {
        return rejectReason;
    }

    public void setRejectReason(String rejectReason) {
        this.rejectReason = rejectReason;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }

    public String getAckStage() {
        return ackStage;
    }

    public void setAckStage(String ackStage) {
        this.ackStage = ackStage;
    }

    public OffsetDateTime getSentAt() {
        return sentAt;
    }

    public void setSentAt(OffsetDateTime sentAt) {
        this.sentAt = sentAt;
    }

    public OffsetDateTime getAckedAt() {
        return ackedAt;
    }

    public void setAckedAt(OffsetDateTime ackedAt) {
        this.ackedAt = ackedAt;
    }

    public Double getReadbackValue() {
        return readbackValue;
    }

    public void setReadbackValue(Double readbackValue) {
        this.readbackValue = readbackValue;
    }

    public OffsetDateTime getExpireAt() {
        return expireAt;
    }

    public void setExpireAt(OffsetDateTime expireAt) {
        this.expireAt = expireAt;
    }

    public OffsetDateTime getTimeoutAt() {
        return timeoutAt;
    }

    public void setTimeoutAt(OffsetDateTime timeoutAt) {
        this.timeoutAt = timeoutAt;
    }

    public String getTraceId() {
        return traceId;
    }

    public void setTraceId(String traceId) {
        this.traceId = traceId;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(OffsetDateTime createdAt) {
        this.createdAt = createdAt;
    }

    public OffsetDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(OffsetDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }
}
