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
 * 重算差异（domain-model.md 不变量 12）：已人工修正的结算被重算时生成待审核记录。
 */
@TableName(value = "energy_settlement_diff", autoResultMap = true)
public class EnergySettlementDiffEntity {

    @TableId(type = IdType.INPUT)
    public Long id;

    public Long projectId;

    public Long meterId;

    public LocalDate statDate;

    public Long settlementId;

    /** 已确认（可能是人工修正后）的用量。 */
    public BigDecimal settledUsage;

    /** 本次重算得到的用量。 */
    public BigDecimal recomputedUsage;

    public String quality;

    @TableField(typeHandler = JsonbTypeHandler.class)
    public Map<String, Object> trace;

    public String status;

    public OffsetDateTime createdAt;
}
