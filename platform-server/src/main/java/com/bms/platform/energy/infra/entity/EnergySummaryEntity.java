package com.bms.platform.energy.infra.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;

/**
 * 维度日汇总（domain-model.md 8.6：{@code energy_summary_daily}）。
 */
@TableName("energy_summary_daily")
public class EnergySummaryEntity {

    @TableId(type = IdType.INPUT)
    public Long id;

    public Long projectId;

    public LocalDate statDate;

    /** PROJECT / SPACE / CATEGORY / TENANT。 */
    public String dimKind;

    /** 项目 ID、空间 ID、分项编码、租户 ID 或 UNALLOCATED。 */
    public String dimId;

    public String energyType;

    public BigDecimal usage;

    public BigDecimal carbonKg;

    public String quality;

    /** 实际使用的排放因子年份（factor_stale 为 true 时表示使用了往年因子）。 */
    public Integer factorYear;

    public Boolean factorStale;

    public OffsetDateTime createdAt;

    public OffsetDateTime updatedAt;
}
