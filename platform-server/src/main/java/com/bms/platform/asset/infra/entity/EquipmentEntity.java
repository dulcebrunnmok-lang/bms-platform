package com.bms.platform.asset.infra.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.bms.platform.shared.mybatis.JsonbTypeHandler;
import com.bms.platform.shared.mybatis.StringArrayTypeHandler;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Map;

/**
 * 逻辑设备（domain-model 5.1）：安装在空间内，{@code parentId} 表示组成关系（如冷站下的冷机）。
 */
@TableName(value = "equipment", autoResultMap = true)
public class EquipmentEntity {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long projectId;

    private String code;

    private String name;

    private String equipType;

    private Long templateId;

    private Long spaceId;

    private Long parentId;

    private String vendor;

    private String model;

    private String serialNo;

    private BigDecimal ratedPowerKw;

    private LocalDate installDate;

    private BigDecimal planX;

    private BigDecimal planY;

    private String bimGuid;

    @TableField(typeHandler = StringArrayTypeHandler.class)
    private String[] markers;

    @TableField(typeHandler = JsonbTypeHandler.class)
    private Map<String, Object> tagValues;

    private String brickClass;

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

    public String getEquipType() {
        return equipType;
    }

    public void setEquipType(String equipType) {
        this.equipType = equipType;
    }

    public Long getTemplateId() {
        return templateId;
    }

    public void setTemplateId(Long templateId) {
        this.templateId = templateId;
    }

    public Long getSpaceId() {
        return spaceId;
    }

    public void setSpaceId(Long spaceId) {
        this.spaceId = spaceId;
    }

    public Long getParentId() {
        return parentId;
    }

    public void setParentId(Long parentId) {
        this.parentId = parentId;
    }

    public String getVendor() {
        return vendor;
    }

    public void setVendor(String vendor) {
        this.vendor = vendor;
    }

    public String getModel() {
        return model;
    }

    public void setModel(String model) {
        this.model = model;
    }

    public String getSerialNo() {
        return serialNo;
    }

    public void setSerialNo(String serialNo) {
        this.serialNo = serialNo;
    }

    public BigDecimal getRatedPowerKw() {
        return ratedPowerKw;
    }

    public void setRatedPowerKw(BigDecimal ratedPowerKw) {
        this.ratedPowerKw = ratedPowerKw;
    }

    public LocalDate getInstallDate() {
        return installDate;
    }

    public void setInstallDate(LocalDate installDate) {
        this.installDate = installDate;
    }

    public BigDecimal getPlanX() {
        return planX;
    }

    public void setPlanX(BigDecimal planX) {
        this.planX = planX;
    }

    public BigDecimal getPlanY() {
        return planY;
    }

    public void setPlanY(BigDecimal planY) {
        this.planY = planY;
    }

    public String getBimGuid() {
        return bimGuid;
    }

    public void setBimGuid(String bimGuid) {
        this.bimGuid = bimGuid;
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

    public String getBrickClass() {
        return brickClass;
    }

    public void setBrickClass(String brickClass) {
        this.brickClass = brickClass;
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
