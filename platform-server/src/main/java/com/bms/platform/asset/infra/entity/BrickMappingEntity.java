package com.bms.platform.asset.infra.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.bms.platform.shared.mybatis.StringArrayTypeHandler;

/**
 * Brick 映射（domain-model 3.6）：标签组合 → Brick 类。
 */
@TableName(value = "brick_mapping", autoResultMap = true)
public class BrickMappingEntity {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private String entityKind;

    @TableField(typeHandler = StringArrayTypeHandler.class)
    private String[] requiredMarkers;

    private String equipType;

    private String brickClass;

    private Integer priority;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getEntityKind() {
        return entityKind;
    }

    public void setEntityKind(String entityKind) {
        this.entityKind = entityKind;
    }

    public String[] getRequiredMarkers() {
        return requiredMarkers;
    }

    public void setRequiredMarkers(String[] requiredMarkers) {
        this.requiredMarkers = requiredMarkers;
    }

    public String getEquipType() {
        return equipType;
    }

    public void setEquipType(String equipType) {
        this.equipType = equipType;
    }

    public String getBrickClass() {
        return brickClass;
    }

    public void setBrickClass(String brickClass) {
        this.brickClass = brickClass;
    }

    public Integer getPriority() {
        return priority;
    }

    public void setPriority(Integer priority) {
        this.priority = priority;
    }
}
