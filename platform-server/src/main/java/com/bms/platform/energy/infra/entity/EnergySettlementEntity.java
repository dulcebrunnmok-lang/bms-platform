package com.bms.platform.energy.infra.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.bms.platform.shared.mybatis.JsonbTypeHandler;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Map;

/**
 * 单表日结算（domain-model.md 8.6，energy-calculation.md 第 7、11 节）。
 */
@TableName(value = "energy_settlement_daily", autoResultMap = true)
public class EnergySettlementEntity {

    @TableId(type = IdType.INPUT)
    public Long id;

    public Long projectId;

    public Long meterId;

    public LocalDate statDate;

    public BigDecimal usage;

    public String quality;

    public BigDecimal validRatio;

    @TableField(typeHandler = JsonbTypeHandler.class)
    public Map<String, Object> trace;

    public Integer calcVersion;

    public Boolean adjusted;

    /** 人工修正前的自动计算结果。 */
    public BigDecimal originalUsage;

    public String adjustReason;

    public Long adjustedBy;

    public OffsetDateTime adjustedAt;

    public OffsetDateTime createdAt;

    public OffsetDateTime updatedAt;
}
