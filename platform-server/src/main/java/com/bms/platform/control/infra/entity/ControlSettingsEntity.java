package com.bms.platform.control.infra.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.OffsetDateTime;

/**
 * 项目控制设置（contracts/openapi/control.yaml 的 ControlSettings）：每个项目一行。
 */
@TableName("control_settings")
public class ControlSettingsEntity {

    @TableId(type = IdType.INPUT)
    private Long projectId;

    private Boolean enabled;

    private Integer maxCommandsPerUserPerMinute;

    private Integer maxCommandsPerProjectPerSecond;

    private Integer defaultBacnetPriorityUi;

    private Integer defaultBacnetPrioritySchedule;

    private Integer defaultBacnetPriorityRule;

    private OffsetDateTime updatedAt;

    private Long updatedBy;

    public Long getProjectId() {
        return projectId;
    }

    public void setProjectId(Long projectId) {
        this.projectId = projectId;
    }

    public Boolean getEnabled() {
        return enabled;
    }

    public void setEnabled(Boolean enabled) {
        this.enabled = enabled;
    }

    public Integer getMaxCommandsPerUserPerMinute() {
        return maxCommandsPerUserPerMinute;
    }

    public void setMaxCommandsPerUserPerMinute(Integer maxCommandsPerUserPerMinute) {
        this.maxCommandsPerUserPerMinute = maxCommandsPerUserPerMinute;
    }

    public Integer getMaxCommandsPerProjectPerSecond() {
        return maxCommandsPerProjectPerSecond;
    }

    public void setMaxCommandsPerProjectPerSecond(Integer maxCommandsPerProjectPerSecond) {
        this.maxCommandsPerProjectPerSecond = maxCommandsPerProjectPerSecond;
    }

    public Integer getDefaultBacnetPriorityUi() {
        return defaultBacnetPriorityUi;
    }

    public void setDefaultBacnetPriorityUi(Integer defaultBacnetPriorityUi) {
        this.defaultBacnetPriorityUi = defaultBacnetPriorityUi;
    }

    public Integer getDefaultBacnetPrioritySchedule() {
        return defaultBacnetPrioritySchedule;
    }

    public void setDefaultBacnetPrioritySchedule(Integer defaultBacnetPrioritySchedule) {
        this.defaultBacnetPrioritySchedule = defaultBacnetPrioritySchedule;
    }

    public Integer getDefaultBacnetPriorityRule() {
        return defaultBacnetPriorityRule;
    }

    public void setDefaultBacnetPriorityRule(Integer defaultBacnetPriorityRule) {
        this.defaultBacnetPriorityRule = defaultBacnetPriorityRule;
    }

    public OffsetDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(OffsetDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }

    public Long getUpdatedBy() {
        return updatedBy;
    }

    public void setUpdatedBy(Long updatedBy) {
        this.updatedBy = updatedBy;
    }
}
