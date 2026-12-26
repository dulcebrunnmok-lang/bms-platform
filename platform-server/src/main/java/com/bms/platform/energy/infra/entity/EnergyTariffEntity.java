package com.bms.platform.energy.infra.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.math.BigDecimal;
import java.time.OffsetDateTime;

/**
 * 能耗费率（按能源类型的单价与生效区间）。
 */
@TableName("energy_tariff")
public class EnergyTariffEntity {

    @TableId(type = IdType.INPUT)
    public Long id;

    public Long projectId;

    public String energyType;

    public BigDecimal price;

    public String currency;

    public OffsetDateTime effectiveFrom;

    public OffsetDateTime effectiveTo;

    public String note;

    public Long createdBy;

    public OffsetDateTime createdAt;

    public OffsetDateTime updatedAt;
}
