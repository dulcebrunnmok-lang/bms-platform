package com.bms.platform.energy.infra.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.OffsetDateTime;

/**
 * 换表记录（domain-model 8.3）。
 */
@TableName("meter_replacement")
public class MeterReplacementEntity {

    @TableId(type = IdType.INPUT)
    public Long id;

    public Long projectId;

    public Long meterId;

    public OffsetDateTime replacedAt;

    public Double oldFinalReading;

    public Double newInitialReading;

    public Long operatorId;

    public String remark;

    public OffsetDateTime createdAt;
}
