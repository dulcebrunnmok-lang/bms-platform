package com.bms.platform.asset.infra.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.bms.platform.asset.domain.AcquireMode;
import com.bms.platform.asset.domain.PointSourceType;
import com.bms.platform.asset.domain.PointValueType;
import com.bms.platform.shared.mybatis.JsonbTypeHandler;
import com.bms.platform.shared.mybatis.StringArrayTypeHandler;
import java.time.OffsetDateTime;
import java.util.Map;

/**
 * 点位（domain-model 7.1）：field_device_id 属于 M02 采集拓扑（T14），当前只保存引用。
 */
@TableName(value = "point", autoResultMap = true)
public class PointEntity {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long projectId;

    private String code;

    private String name;

    private Long equipId;

    private Long spaceId;

    private PointSourceType sourceType;

    private PointValueType valueType;

    private Long fieldDeviceId;

    @TableField(typeHandler = JsonbTypeHandler.class)
    private Map<String, Object> address;

    private String expression;

    @TableField(typeHandler = JsonbTypeHandler.class)
    private Map<String, Object> transform;

    private String unit;

    private Integer precision;

    private Double validMin;

    private Double validMax;

    @TableField(typeHandler = JsonbTypeHandler.class)
    private Map<String, Object> enumMap;

    private AcquireMode acquireMode;

    private Integer pollS;

    private Double storeDeadband;

    private Integer heartbeatS;

    private Boolean writable;

    @TableField(typeHandler = JsonbTypeHandler.class)
    private Map<String, Object> writePolicy;

    @TableField(typeHandler = StringArrayTypeHandler.class)
    private String[] markers;

    @TableField(typeHandler = JsonbTypeHandler.class)
    private Map<String, Object> tagValues;

    private String semanticKey;

    private String brickClass;

    private Boolean enabled;

    private OffsetDateTime createdAt;

    private OffsetDateTime updatedAt;

    private Long createdBy;

    private Long updatedBy;

    private Integer version;

    @TableLogic(value = "false", delval = "true")
    private Boolean deleted;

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

    public String getCode() {
        return code;
    }

    public void setCode(String code) {
        this.code = code;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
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

    public PointSourceType getSourceType() {
        return sourceType;
    }

    public void setSourceType(PointSourceType sourceType) {
        this.sourceType = sourceType;
    }

    public PointValueType getValueType() {
        return valueType;
    }

    public void setValueType(PointValueType valueType) {
        this.valueType = valueType;
    }

    public Long getFieldDeviceId() {
        return fieldDeviceId;
    }

    public void setFieldDeviceId(Long fieldDeviceId) {
        this.fieldDeviceId = fieldDeviceId;
    }

    public Map<String, Object> getAddress() {
        return address;
    }

    public void setAddress(Map<String, Object> address) {
        this.address = address;
    }

    public String getExpression() {
        return expression;
    }

    public void setExpression(String expression) {
        this.expression = expression;
    }

    public Map<String, Object> getTransform() {
        return transform;
    }

    public void setTransform(Map<String, Object> transform) {
        this.transform = transform;
    }

    public String getUnit() {
        return unit;
    }

    public void setUnit(String unit) {
        this.unit = unit;
    }

    public Integer getPrecision() {
        return precision;
    }

    public void setPrecision(Integer precision) {
        this.precision = precision;
    }

    public Double getValidMin() {
        return validMin;
    }

    public void setValidMin(Double validMin) {
        this.validMin = validMin;
    }

    public Double getValidMax() {
        return validMax;
    }

    public void setValidMax(Double validMax) {
        this.validMax = validMax;
    }

    public Map<String, Object> getEnumMap() {
        return enumMap;
    }

    public void setEnumMap(Map<String, Object> enumMap) {
        this.enumMap = enumMap;
    }

    public AcquireMode getAcquireMode() {
        return acquireMode;
    }

    public void setAcquireMode(AcquireMode acquireMode) {
        this.acquireMode = acquireMode;
    }

    public Integer getPollS() {
        return pollS;
    }

    public void setPollS(Integer pollS) {
        this.pollS = pollS;
    }

    public Double getStoreDeadband() {
        return storeDeadband;
    }

    public void setStoreDeadband(Double storeDeadband) {
        this.storeDeadband = storeDeadband;
    }

    public Integer getHeartbeatS() {
        return heartbeatS;
    }

    public void setHeartbeatS(Integer heartbeatS) {
        this.heartbeatS = heartbeatS;
    }

    public Boolean getWritable() {
        return writable;
    }

    public void setWritable(Boolean writable) {
        this.writable = writable;
    }

    public Map<String, Object> getWritePolicy() {
        return writePolicy;
    }

    public void setWritePolicy(Map<String, Object> writePolicy) {
        this.writePolicy = writePolicy;
    }

    public String[] getMarkers() {
        return markers;
    }

    public void setMarkers(String[] markers) {
        this.markers = markers;
    }

    public Map<String, Object> getTagValues() {
        return tagValues;
    }

    public void setTagValues(Map<String, Object> tagValues) {
        this.tagValues = tagValues;
    }

    public String getSemanticKey() {
        return semanticKey;
    }

    public void setSemanticKey(String semanticKey) {
        this.semanticKey = semanticKey;
    }

    public String getBrickClass() {
        return brickClass;
    }

    public void setBrickClass(String brickClass) {
        this.brickClass = brickClass;
    }

    public Boolean getEnabled() {
        return enabled;
    }

    public void setEnabled(Boolean enabled) {
        this.enabled = enabled;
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

    public Long getCreatedBy() {
        return createdBy;
    }

    public void setCreatedBy(Long createdBy) {
        this.createdBy = createdBy;
    }

    public Long getUpdatedBy() {
        return updatedBy;
    }

    public void setUpdatedBy(Long updatedBy) {
        this.updatedBy = updatedBy;
    }

    public Integer getVersion() {
        return version;
    }

    public void setVersion(Integer version) {
        this.version = version;
    }

    public Boolean getDeleted() {
        return deleted;
    }

    public void setDeleted(Boolean deleted) {
        this.deleted = deleted;
    }
}
