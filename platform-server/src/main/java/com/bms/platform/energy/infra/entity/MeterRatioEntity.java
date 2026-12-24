package com.bms.platform.energy.infra.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.math.BigDecimal;
import java.time.OffsetDateTime;

/**
 * 倍率历史（domain-model 8.2）：只能新增，生效区间不允许重叠。
 */
@TableName("meter_ratio_history")
public class MeterRatioEntity {

    @TableId(type = IdType.INPUT)
    public Long id;

    public Long projectId;

    public Long meterId;

    public BigDecimal ctRatio;

    public BigDecimal ptRatio;

    public BigDecimal multiplier;

    public OffsetDateTime effectiveFrom;

    public OffsetDateTime effectiveTo;

    public String reason;

    public Long operatorId;

    public OffsetDateTime createdAt;
}
