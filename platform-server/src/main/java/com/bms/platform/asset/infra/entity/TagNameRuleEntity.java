package com.bms.platform.asset.infra.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.bms.platform.shared.mybatis.StringArrayTypeHandler;

/**
 * 标签名称推荐规则（domain-model 3.6）：pattern 匹配点位名称，推荐 markers；只作为建议，人工确认后写入。
 */
@TableName(value = "tag_name_rule", autoResultMap = true)
public class TagNameRuleEntity {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long projectId;

    private String pattern;

    @TableField(typeHandler = StringArrayTypeHandler.class)
    private String[] markers;

    private Double confidence;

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

    public String getPattern() {
        return pattern;
    }

    public void setPattern(String pattern) {
        this.pattern = pattern;
    }

    public String[] getMarkers() {
        return markers;
    }

    public void setMarkers(String[] markers) {
        this.markers = markers;
    }

    public Double getConfidence() {
        return confidence;
    }

    public void setConfidence(Double confidence) {
        this.confidence = confidence;
    }
}
