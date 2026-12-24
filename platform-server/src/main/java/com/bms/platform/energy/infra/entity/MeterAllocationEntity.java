package com.bms.platform.energy.infra.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.math.BigDecimal;
import java.time.OffsetDateTime;

/**
 * 分摊规则（domain-model 8.4，不变量 7）。
 */
@TableName("meter_allocation")
public class MeterAllocationEntity {

    @TableId(type = IdType.INPUT)
    public Long id;

    public Long projectId;

    public Long meterId;

    public String targetKind;

    public String targetId;

    public BigDecimal coefficient;

    public OffsetDateTime effectiveFrom;

    public OffsetDateTime effectiveTo;

    public OffsetDateTime createdAt;
}
