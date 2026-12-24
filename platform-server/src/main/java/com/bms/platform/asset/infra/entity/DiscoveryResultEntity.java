package com.bms.platform.asset.infra.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.bms.platform.shared.mybatis.JsonbTypeHandler;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * 设备自动发现结果暂存区（contracts/openapi/assets.yaml {@code DiscoveryResult}）。
 *
 * <p>{@code objects} 中每个元素形如
 * {@code {"objectType":"ANALOG_INPUT","objectInstance":0,"name":"送风温度","valueType":"ANALOG"}}。
 */
@TableName(value = "discovery_result", autoResultMap = true)
public class DiscoveryResultEntity {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long projectId;

    private Long gatewayId;

    private String reqId;

    private Integer deviceInstance;

    private String deviceName;

    @TableField(typeHandler = JsonbTypeHandler.class)
    private List<Object> objects;

    private Boolean adopted;

    private OffsetDateTime discoveredAt;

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

    public String getReqId() {
        return reqId;
    }

    public void setReqId(String reqId) {
        this.reqId = reqId;
    }

    public Integer getDeviceInstance() {
        return deviceInstance;
    }

    public void setDeviceInstance(Integer deviceInstance) {
        this.deviceInstance = deviceInstance;
    }

    public String getDeviceName() {
        return deviceName;
    }

    public void setDeviceName(String deviceName) {
        this.deviceName = deviceName;
    }

    public List<Object> getObjects() {
        return objects;
    }

    public void setObjects(List<Object> objects) {
        this.objects = objects;
    }

    public Boolean getAdopted() {
        return adopted;
    }

    public void setAdopted(Boolean adopted) {
        this.adopted = adopted;
    }

    public OffsetDateTime getDiscoveredAt() {
        return discoveredAt;
    }

    public void setDiscoveredAt(OffsetDateTime discoveredAt) {
        this.discoveredAt = discoveredAt;
    }
}
