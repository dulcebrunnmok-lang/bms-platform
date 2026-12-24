package com.bms.platform.asset.infra.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.bms.platform.asset.domain.DiscoveryKind;
import com.bms.platform.shared.mybatis.JsonbTypeHandler;
import java.time.OffsetDateTime;
import java.util.Map;

/**
 * 设备自动发现请求（mqtt-protocol.md 2：{@code {p}/{gw}/discovery}）。
 *
 * <p>平台落库后由网关侧（T21）通过 MQTT 订阅并执行，结果写入 {@link DiscoveryResultEntity}。
 */
@TableName(value = "discovery_request", autoResultMap = true)
public class DiscoveryRequestEntity {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long projectId;

    private Long gatewayId;

    private Long channelId;

    private String reqId;

    private DiscoveryKind kind;

    @TableField(typeHandler = JsonbTypeHandler.class)
    private Map<String, Object> params;

    private String status;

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

    public Long getGatewayId() {
        return gatewayId;
    }

    public void setGatewayId(Long gatewayId) {
        this.gatewayId = gatewayId;
    }

    public Long getChannelId() {
        return channelId;
    }

    public void setChannelId(Long channelId) {
        this.channelId = channelId;
    }

    public String getReqId() {
        return reqId;
    }

    public void setReqId(String reqId) {
        this.reqId = reqId;
    }

    public DiscoveryKind getKind() {
        return kind;
    }

    public void setKind(DiscoveryKind kind) {
        this.kind = kind;
    }

    public Map<String, Object> getParams() {
        return params;
    }

    public void setParams(Map<String, Object> params) {
        this.params = params;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(OffsetDateTime createdAt) {
        this.createdAt = createdAt;
    }
}
