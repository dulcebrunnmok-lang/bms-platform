package com.bms.platform.asset.infra.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.bms.platform.asset.domain.SpaceType;
import com.bms.platform.shared.mybatis.JsonbTypeHandler;
import com.bms.platform.shared.mybatis.StringArrayTypeHandler;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.Map;

/**
 * 空间（单表树，domain-model 4.3）：物化路径 + 深度，子树查询用前缀匹配。
 */
@TableName(value = "space", autoResultMap = true)
public class SpaceEntity {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long projectId;

    private Long parentId;

    private SpaceType type;

    private String code;

    private String name;

    private String path;

    private Integer depth;

    private Integer sortNo;

    private BigDecimal areaM2;

    private String usageType;

    private Integer floorNo;

    private BigDecimal elevationM;

    private Long planFileId;

    @TableField(typeHandler = JsonbTypeHandler.class)
    private Map<String, Object> geometry;

    private String bimGuid;

    @TableField(typeHandler = StringArrayTypeHandler.class)
    private String[] markers;

    @TableField(typeHandler = JsonbTypeHandler.class)
    private Map<String, Object> tagValues;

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

    public Long getParentId() {
        return parentId;
    }

    public void setParentId(Long parentId) {
        this.parentId = parentId;
    }

    public SpaceType getType() {
        return type;
    }

    public void setType(SpaceType type) {
        this.type = type;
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

    public String getPath() {
        return path;
    }

    public void setPath(String path) {
        this.path = path;
    }

    public Integer getDepth() {
        return depth;
    }

    public void setDepth(Integer depth) {
        this.depth = depth;
    }

    public Integer getSortNo() {
        return sortNo;
    }

    public void setSortNo(Integer sortNo) {
        this.sortNo = sortNo;
    }

    public BigDecimal getAreaM2() {
        return areaM2;
    }

    public void setAreaM2(BigDecimal areaM2) {
        this.areaM2 = areaM2;
    }

    public String getUsageType() {
        return usageType;
    }

    public void setUsageType(String usageType) {
        this.usageType = usageType;
    }

    public Integer getFloorNo() {
        return floorNo;
    }

    public void setFloorNo(Integer floorNo) {
        this.floorNo = floorNo;
    }

    public BigDecimal getElevationM() {
        return elevationM;
    }

    public void setElevationM(BigDecimal elevationM) {
        this.elevationM = elevationM;
    }

    public Long getPlanFileId() {
        return planFileId;
    }

    public void setPlanFileId(Long planFileId) {
        this.planFileId = planFileId;
    }

    public Map<String, Object> getGeometry() {
        return geometry;
    }

    public void setGeometry(Map<String, Object> geometry) {
        this.geometry = geometry;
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
