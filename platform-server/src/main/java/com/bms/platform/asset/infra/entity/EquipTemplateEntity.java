package com.bms.platform.asset.infra.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.bms.platform.shared.mybatis.JsonbTypeHandler;
import com.bms.platform.shared.mybatis.StringArrayTypeHandler;
import java.util.List;
import java.util.Map;

/**
 * 设备模板（domain-model 3.6）：project_id 为空表示系统内置。
 */
@TableName(value = "equip_template", autoResultMap = true)
public class EquipTemplateEntity {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long projectId;

    private String equipType;

    private String name;

    @TableField(typeHandler = StringArrayTypeHandler.class)
    private String[] markers;

    @TableField(typeHandler = JsonbTypeHandler.class)
    private List<Map<String, Object>> pointSpecs;

    private Integer version;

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

    public String getEquipType() {
        return equipType;
    }

    public void setEquipType(String equipType) {
        this.equipType = equipType;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String[] getMarkers() {
        return markers;
    }

    public void setMarkers(String[] markers) {
        this.markers = markers;
    }

    public List<Map<String, Object>> getPointSpecs() {
        return pointSpecs;
    }

    public void setPointSpecs(List<Map<String, Object>> pointSpecs) {
        this.pointSpecs = pointSpecs;
    }

    public Integer getVersion() {
        return version;
    }

    public void setVersion(Integer version) {
        this.version = version;
    }
}
