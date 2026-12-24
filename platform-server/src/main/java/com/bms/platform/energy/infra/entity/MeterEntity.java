package com.bms.platform.energy.infra.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.OffsetDateTime;

/**
 * 计量表（domain-model 8.1）。
 */
@TableName("meter")
public class MeterEntity {

    @TableId(type = IdType.INPUT)
    public Long id;

    public Long projectId;

    public String code;

    public String name;

    public String meterKind;

    public Long pointId;

    public String formula;

    public String energyType;

    public String unit;

    public Long parentId;

    public String categoryCode;

    public Boolean isBilling;

    public Double rolloverValue;

    public Double maxHourlyUsage;

    public java.math.BigDecimal lossThresholdPct;

    public Boolean enabled;

    public OffsetDateTime createdAt;

    public OffsetDateTime updatedAt;

    public Long createdBy;

    public Long updatedBy;

    public Integer version;

    public Boolean deleted;
}
