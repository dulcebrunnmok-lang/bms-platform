package com.bms.platform.energy.infra.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.math.BigDecimal;
import java.time.OffsetDateTime;

/**
 * 租户（domain-model 8.4，用于分户计量）。
 */
@TableName("tenant")
public class TenantEntity {

    @TableId(type = IdType.INPUT)
    public Long id;

    public Long projectId;

    public String code;

    public String name;

    public String contact;

    public BigDecimal areaM2;

    public OffsetDateTime createdAt;

    public OffsetDateTime updatedAt;

    public Boolean deleted;
}
