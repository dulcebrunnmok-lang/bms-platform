package com.bms.platform.timeseries.api;

import java.util.List;

/**
 * 单表小时用量存储（domain-model.md 8.6、10.3）：TDengine {@code st_energy_1h}。
 *
 * <p>小时用量属于时序数据，只由 M08 计算后写入；结算与汇总结果存 PostgreSQL。
 * 同一“表 + 小时”重复写入必须覆盖而不是追加，保证重算是幂等的。
 */
public interface EnergyUsageStore {

    /** 写入小时用量；同一小时重复写入时以最后一次为准。 */
    void writeHourly(long projectId, long meterId, List<EnergyHour> hours);

    /** 查询 [fromMillis, toMillis) 内的小时用量，按小时升序。 */
    List<EnergyHour> queryHourly(long meterId, long fromMillis, long toMillis);
}
