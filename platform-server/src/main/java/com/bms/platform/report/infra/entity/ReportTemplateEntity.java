package com.bms.platform.report.infra.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.bms.platform.shared.mybatis.JsonbTypeHandler;
import java.time.OffsetDateTime;

/** 报表模板（M11）：kind 决定数据来源与粒度，cronExpr 支持定时生成。 */
@TableName(value = "report_template", autoResultMap = true)
public class ReportTemplateEntity {

    @TableId(type = IdType.INPUT)
    public Long id;

    public Long projectId;

    public String name;

    public String kind;

    public String cronExpr;

    public Boolean enabled;

    @TableField(typeHandler = JsonbTypeHandler.class)
    public Object params;

    public Long createdBy;

    public Long updatedBy;

    public OffsetDateTime createdAt;

    public OffsetDateTime updatedAt;

    public Integer version;

    public Boolean deleted;
}
