package com.bms.platform.timeseries.api;

import java.time.Duration;
import java.util.List;
import java.util.Optional;

/**
 * 时序访问入口（dev-conventions.md 2.1-4：只有 timeseries.infra 可以引用 TDengine 驱动）。
 *
 * <p>业务模块只能通过本接口访问 TDengine，不得把时序数据写入 PostgreSQL。
 * 所有时间参数使用 Unix 毫秒，避免服务器默认时区参与计算。
 */
public interface TimeSeriesRepository {

    /**
     * 批量写入原始数据：首次写入时自动创建子表 {@code t_{pointId}}。
     *
     * <p>质量码带 {@link QualityCodes#BACKFILL} 的采样会按“点位 + 时间段”写入重算队列
     * （domain-model.md 10.4）。
     */
    void write(List<PointSample> samples);

    /** 查询原始数据。 */
    List<TsValue> queryRaw(long pointId, PointValueType type, long fromMillis, long toMillis);

    /**
     * 查询原始数据，最多返回 {@code limit} 行。
     *
     * <p>原始数据的行数取决于采样率，无法只按时长估算，M05 用本方法判断是否超过 maxPoints：
     * 读取 {@code maxPoints + 1} 行即可知道是否需要升到更粗的精度。
     */
    default List<TsValue> queryRaw(long pointId, PointValueType type, long fromMillis, long toMillis, int limit) {
        List<TsValue> values = queryRaw(pointId, type, fromMillis, toMillis);
        return values.size() <= limit ? values : values.subList(0, limit);
    }

    /** 查询模拟量降采样数据。 */
    List<AnalogBucket> queryAnalog(long pointId, Resolution resolution, long fromMillis, long toMillis);

    /** 查询开关量降采样数据。 */
    List<DigitalBucket> queryDigital(long pointId, Resolution resolution, long fromMillis, long toMillis);

    /** 查询累计量降采样数据。 */
    List<AccumBucket> queryAccum(long pointId, Resolution resolution, long fromMillis, long toMillis);

    /** 最新值（按设备时间取最后一行）；无数据时返回空。 */
    Optional<TsValue> latest(long pointId, PointValueType type);

    /** 写入按项目时区计算出的日聚合结果（{@code st_analog_1d}，修订 A2）。 */
    void writeAnalogDaily(long projectId, long pointId, List<AnalogBucket> dailyBuckets);

    /** 按查询范围自动选择精度（domain-model.md 10.5）。 */
    default Resolution resolve(long fromMillis, long toMillis) {
        return Resolution.forRange(Duration.ofMillis(Math.max(0L, toMillis - fromMillis)));
    }
}
