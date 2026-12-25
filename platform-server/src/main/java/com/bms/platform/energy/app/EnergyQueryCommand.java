package com.bms.platform.energy.app;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * 能耗查询命令（contracts/openapi/energy.yaml 的 EnergyQueryRequest）。
 *
 * @param dimension    维度：PROJECT / SPACE / CATEGORY / TENANT
 * @param dimensionIds 维度取值；为空表示该维度的全部取值
 * @param energyType   能源类型
 * @param granularity  时间粒度：HOUR / DAY / MONTH / YEAR
 * @param from         起始时间（含）
 * @param to           结束时间（含）
 * @param compare      对比方式：NONE / YOY（同比）/ MOM（环比）
 */
public record EnergyQueryCommand(String dimension, List<String> dimensionIds, String energyType,
        String granularity, OffsetDateTime from, OffsetDateTime to, String compare) {
}
