package com.bms.platform.strategy.infra.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.bms.platform.shared.mybatis.JsonbTypeHandler;
import java.time.OffsetDateTime;

/**
 * 节假日日历（M09）。
 */
@TableName(value = "calendar", autoResultMap = true)
public class CalendarEntity {

    @TableId(type = IdType.INPUT)
    public Long id;

    public Long projectId;

    public String name;

    @TableField(typeHandler = JsonbTypeHandler.class)
    public Object holidays;

    public Long createdBy;

    public Long updatedBy;

    public OffsetDateTime createdAt;

    public OffsetDateTime updatedAt;

    public Integer version;

    public Boolean deleted;
}
