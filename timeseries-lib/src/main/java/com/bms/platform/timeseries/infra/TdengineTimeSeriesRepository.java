package com.bms.platform.timeseries.infra;

import com.bms.platform.timeseries.api.AccumBucket;
import com.bms.platform.timeseries.api.AnalogBucket;
import com.bms.platform.timeseries.api.DigitalBucket;
import com.bms.platform.timeseries.api.PointSample;
import com.bms.platform.timeseries.api.PointValueType;
import com.bms.platform.timeseries.api.QualityCodes;
import com.bms.platform.timeseries.api.RecomputeQueue;
import com.bms.platform.timeseries.api.RecomputeTask;
import com.bms.platform.timeseries.api.Resolution;
import com.bms.platform.timeseries.api.TimeSeriesRepository;
import com.bms.platform.timeseries.api.TsValue;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import javax.sql.DataSource;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * TDengine 实现（dev-conventions.md 2.1-4：本类所在的 timeseries.infra 是唯一可访问 TDengine 的地方）。
 *
 * <p>写入使用 TDengine 的“自动建表写入”语法，首次写入自动创建子表 {@code t_{pointId}}；
 * 每批不超过 1000 行（dev-conventions.md 3.2）。查询用 {@code tbname} 过滤超级表，
 * 避免访问不存在的子表报错。
 */
public class TdengineTimeSeriesRepository implements TimeSeriesRepository {

    /** 单条 INSERT 的最大行数（dev-conventions.md 3.2）。 */
    static final int MAX_ROWS_PER_INSERT = 1000;

    private final JdbcTemplate jdbcTemplate;
    private final RecomputeQueue recomputeQueue;

    public TdengineTimeSeriesRepository(DataSource dataSource, RecomputeQueue recomputeQueue) {
        this.jdbcTemplate = new JdbcTemplate(dataSource);
        this.recomputeQueue = recomputeQueue;
    }

    @Override
    public void write(List<PointSample> samples) {
        if (samples.isEmpty()) {
            return;
        }
        Map<GroupKey, List<PointSample>> groups = new LinkedHashMap<>();
        for (PointSample sample : samples) {
            groups.computeIfAbsent(new GroupKey(sample.type().family(), sample.pointId()),
                    key -> new ArrayList<>()).add(sample);
        }
        groups.forEach(this::insertGroup);
        enqueueBackfills(samples);
    }

    private void insertGroup(GroupKey key, List<PointSample> group) {
        for (int offset = 0; offset < group.size(); offset += MAX_ROWS_PER_INSERT) {
            List<PointSample> chunk = group.subList(offset, Math.min(offset + MAX_ROWS_PER_INSERT, group.size()));
            String sql = TdengineSqlBuilder.insertRaw(key.family(), key.pointId(), chunk.size());
            List<Object> params = new ArrayList<>(3 + chunk.size() * TdengineSqlBuilder.RAW_VALUE_COLUMNS);
            PointSample first = chunk.get(0);
            params.add(first.projectId());
            params.add(first.pointId());
            params.add(first.gatewayId());
            for (PointSample sample : chunk) {
                params.add(new Timestamp(sample.tsMillis()));
                params.add(columnValue(key.family(), sample.value()));
                params.add(sample.quality());
                params.add(new Timestamp(sample.rtsMillis()));
            }
            jdbcTemplate.update(sql, params.toArray());
        }
    }

    /** 开关量/枚举是 INT 列，其余是 DOUBLE 列。 */
    private static Object columnValue(PointValueType.Family family, double value) {
        return family == PointValueType.Family.DIGITAL ? (int) Math.round(value) : value;
    }

    /** 补传数据（BACKFILL）按“点位 + 时间段”入队重算（domain-model.md 10.4）。 */
    private void enqueueBackfills(List<PointSample> samples) {
        if (recomputeQueue == null) {
            return;
        }
        Map<GroupKey, long[]> ranges = new LinkedHashMap<>();
        Map<GroupKey, PointValueType> types = new LinkedHashMap<>();
        for (PointSample sample : samples) {
            if (!QualityCodes.isBackfill(sample.quality())) {
                continue;
            }
            GroupKey key = new GroupKey(sample.type().family(), sample.pointId());
            types.put(key, sample.type());
            long[] range = ranges.get(key);
            if (range == null) {
                ranges.put(key, new long[] {sample.tsMillis(), sample.tsMillis()});
            } else {
                range[0] = Math.min(range[0], sample.tsMillis());
                range[1] = Math.max(range[1], sample.tsMillis());
            }
        }
        ranges.forEach((key, range) -> recomputeQueue.enqueue(new RecomputeTask(
                projectIdOf(samples, key), key.pointId(), types.get(key), range[0], range[1])));
    }

    private static long projectIdOf(List<PointSample> samples, GroupKey key) {
        for (PointSample sample : samples) {
            if (sample.pointId() == key.pointId()) {
                return sample.projectId();
            }
        }
        return 0L;
    }

    @Override
    public List<TsValue> queryRaw(long pointId, PointValueType type, long fromMillis, long toMillis) {
        return jdbcTemplate.query(TdengineSqlBuilder.selectRaw(type.family()),
                (rs, rowNum) -> new TsValue(
                        rs.getTimestamp(1).getTime(),
                        rs.getDouble(2),
                        rs.getInt(3),
                        rs.getTimestamp(4).getTime()),
                TdengineSqlBuilder.childTable(pointId), new Timestamp(fromMillis), new Timestamp(toMillis));
    }

    @Override
    public List<TsValue> queryRaw(long pointId, PointValueType type, long fromMillis, long toMillis, int limit) {
        return jdbcTemplate.query(TdengineSqlBuilder.selectRawWithLimit(type.family()),
                (rs, rowNum) -> new TsValue(
                        rs.getTimestamp(1).getTime(),
                        rs.getDouble(2),
                        rs.getInt(3),
                        rs.getTimestamp(4).getTime()),
                TdengineSqlBuilder.childTable(pointId), new Timestamp(fromMillis), new Timestamp(toMillis), limit);
    }

    @Override
    public List<AnalogBucket> queryAnalog(long pointId, Resolution resolution, long fromMillis, long toMillis) {
        requireAggregateResolution(resolution);
        return jdbcTemplate.query(TdengineSqlBuilder.selectAnalog(resolution),
                (rs, rowNum) -> new AnalogBucket(
                        rs.getTimestamp(1).getTime(),
                        rs.getDouble(2), rs.getDouble(3), rs.getDouble(4),
                        rs.getDouble(5), rs.getDouble(6), rs.getLong(7)),
                TdengineSqlBuilder.childTable(pointId), new Timestamp(fromMillis), new Timestamp(toMillis));
    }

    @Override
    public List<DigitalBucket> queryDigital(long pointId, Resolution resolution, long fromMillis, long toMillis) {
        return jdbcTemplate.query(TdengineSqlBuilder.selectDigital(resolution),
                (rs, rowNum) -> new DigitalBucket(
                        rs.getTimestamp(1).getTime(), rs.getInt(2), rs.getInt(3)),
                TdengineSqlBuilder.childTable(pointId), new Timestamp(fromMillis), new Timestamp(toMillis));
    }

    @Override
    public List<AccumBucket> queryAccum(long pointId, Resolution resolution, long fromMillis, long toMillis) {
        return jdbcTemplate.query(TdengineSqlBuilder.selectAccum(resolution),
                (rs, rowNum) -> new AccumBucket(
                        rs.getTimestamp(1).getTime(),
                        rs.getDouble(2), rs.getDouble(3), rs.getDouble(4), rs.getDouble(5), rs.getLong(6)),
                TdengineSqlBuilder.childTable(pointId), new Timestamp(fromMillis), new Timestamp(toMillis));
    }

    @Override
    public Optional<TsValue> latest(long pointId, PointValueType type) {
        return jdbcTemplate.query(TdengineSqlBuilder.selectLatest(type.family()), rs -> {
            if (!rs.next() || rs.getTimestamp(1) == null) {
                return Optional.empty();
            }
            return Optional.of(new TsValue(
                    rs.getTimestamp(1).getTime(),
                    rs.getDouble(2),
                    rs.getInt(3),
                    rs.getTimestamp(4).getTime()));
        }, TdengineSqlBuilder.childTable(pointId));
    }

    @Override
    public void writeAnalogDaily(long projectId, long pointId, List<AnalogBucket> dailyBuckets) {
        if (dailyBuckets.isEmpty()) {
            return;
        }
        for (int offset = 0; offset < dailyBuckets.size(); offset += MAX_ROWS_PER_INSERT) {
            List<AnalogBucket> chunk =
                    dailyBuckets.subList(offset, Math.min(offset + MAX_ROWS_PER_INSERT, dailyBuckets.size()));
            String sql = TdengineSqlBuilder.insertAnalogDaily(pointId, chunk.size());
            List<Object> params = new ArrayList<>(2 + chunk.size() * TdengineSqlBuilder.ANALOG_BUCKET_COLUMNS);
            params.add(projectId);
            params.add(pointId);
            for (AnalogBucket bucket : chunk) {
                params.add(new Timestamp(bucket.tsMillis()));
                params.add(bucket.avg());
                params.add(bucket.min());
                params.add(bucket.max());
                params.add(bucket.first());
                params.add(bucket.last());
                params.add(bucket.count());
            }
            jdbcTemplate.update(sql, params.toArray());
        }
    }

    private static void requireAggregateResolution(Resolution resolution) {
        if (resolution == Resolution.RAW) {
            throw new IllegalArgumentException("降采样查询不支持 RAW 精度");
        }
    }

    /** 写入分组键：聚合族 + 点位。 */
    private record GroupKey(PointValueType.Family family, long pointId) {
    }
}
