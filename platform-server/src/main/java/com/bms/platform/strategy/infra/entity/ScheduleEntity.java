package com.bms.platform.strategy.infra.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.bms.platform.shared.mybatis.JsonbTypeHandler;
import java.time.OffsetDateTime;

/**
 * 周计划 + 例外日日程（M09）。slots / exceptions 为 JSONB。
 */
@TableName(value = "schedule", autoResultMap = true)
public class ScheduleEntity {

    @TableId(type = IdType.INPUT)
    public Long id;

    public Long projectId;

    public String name;

    public Long calendarId;

    public Boolean enabled;

    @TableField(typeHandler = JsonbTypeHandler.class)
    public Object slots;

    @TableField(typeHandler = JsonbTypeHandler.class)
    public Object exceptions;

    public Long createdBy;

    public Long updatedBy;

    public OffsetDateTime createdAt;

    public OffsetDateTime updatedAt;

    public Integer version;

    public Boolean deleted;
}
