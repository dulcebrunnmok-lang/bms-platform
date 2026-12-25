package com.bms.platform.energy.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * 能耗报表数据（M11）：与 {@code POST /energy/query} 使用同一汇总服务，
 * 保证月报等报表与查询接口的数据一致。
 */
public interface EnergyReportApi {

    List<EnergyUsageRow> usage(long projectId, String energyType, String granularity, LocalDate from,
            LocalDate to);

    /** 项目维度小时用量（M13 异常检测基线）。 */
    List<HourlyUsageRow> hourly(long projectId, String energyType, OffsetDateTime from,
            OffsetDateTime to);

    /**
     * @param statTime 粒度起始时间（项目时区）
     * @param usage    用量
     * @param carbonKg 碳排放
     * @param quality  数据质量（GOOD / ESTIMATED / INCOMPLETE）
     */
    record EnergyUsageRow(OffsetDateTime statTime, BigDecimal usage, BigDecimal carbonKg, String quality) {
    }

    record HourlyUsageRow(OffsetDateTime hourStart, BigDecimal usage) {
    }
}
