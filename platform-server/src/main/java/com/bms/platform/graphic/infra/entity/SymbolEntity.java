package com.bms.platform.graphic.infra.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.OffsetDateTime;

/**
 * 图元库（domain-model 9.4 组态图元）：{@code project_id} 为空表示内置图元。
 */
@TableName("symbol")
public class SymbolEntity {

    @TableId(type = IdType.INPUT)
    public Long id;

    public Long projectId;

    public String code;

    public String name;

    public String category;

    public String svg;

    public OffsetDateTime createdAt;

    public OffsetDateTime updatedAt;

    public Long createdBy;

    public Long updatedBy;

    public Integer version;
}
