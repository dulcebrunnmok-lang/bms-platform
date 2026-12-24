package com.bms.platform.energy.infra.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.math.BigDecimal;
import java.time.OffsetDateTime;

/**
 * 碳排放因子（domain-model 8.5）：全局默认 + 项目覆盖。
 */
@TableName("carbon_factor")
public class CarbonFactorEntity {

    @TableId(type = IdType.INPUT)
    public Long id;

    public Long projectId;

    public String energyType;

    public String gridRegion;

    public Integer year;

    public BigDecimal factor;

    public String unit;

    public String source;

    public OffsetDateTime createdAt;
}
