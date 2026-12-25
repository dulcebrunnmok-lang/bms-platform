package com.bms.platform.report.infra.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.bms.platform.shared.mybatis.JsonbTypeHandler;
import java.time.LocalDate;
import java.time.OffsetDateTime;

/** 已生成报表（M11）：content 保存列与行，导出时由应用渲染 Excel/PDF。 */
@TableName(value = "report_record", autoResultMap = true)
public class ReportRecordEntity {

    @TableId(type = IdType.INPUT)
    public Long id;

    public Long projectId;

    public Long templateId;

    public String name;

    public String kind;

    public LocalDate periodStart;

    public LocalDate periodEnd;

    public String status;

    @TableField(typeHandler = JsonbTypeHandler.class)
    public Object content;

    public String error;

    public OffsetDateTime generatedAt;

    public Long createdBy;

    public OffsetDateTime createdAt;
}
