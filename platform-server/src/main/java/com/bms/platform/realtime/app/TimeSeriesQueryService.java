package com.bms.platform.realtime.app;

import com.bms.platform.asset.api.PointRef;
import com.bms.platform.realtime.app.view.PointSeriesView;
import com.bms.platform.realtime.app.view.SeriesPointView;
import com.bms.platform.realtime.app.view.TimeSeriesResultView;
import com.bms.platform.realtime.domain.ResolutionCodes;
import com.bms.platform.realtime.domain.ResolutionPlan;
import com.bms.platform.timeseries.api.PointValueType;
import com.bms.platform.timeseries.api.QualityCodes;
import com.bms.platform.timeseries.api.Resolution;
import com.bms.platform.timeseries.api.TimeSeriesRepository;
import com.bms.platform.timeseries.api.TsValue;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;

/**
 * 历史曲线查询引擎（api-design.md 3.1、domain-model 10.5）。
 *
 * <p>精度规则由 {@link ResolutionPlan} 决定；原始数据的行数无法按时长估算，
 * 因此先按 {@code maxPoints + 1} 行读取，溢出时自动升到更粗的精度后重新查询，
 * 并在结果中返回实际使用的精度。
 *
 * <p>降采样表没有质量码列，聚合结果统一标记为 GOOD；原始数据保留真实质量码。
 */
@Service
public class TimeSeriesQueryService {

    private final TimeSeriesRepository repository;

    public TimeSeriesQueryService(TimeSeriesRepository repository) {
        this.repository = repository;
    }

    public TimeSeriesResultView query(List<PointRef> points, TimeSeriesQueryCommand command) {
        long range = command.toMillis() - command.fromMillis();
        boolean analogOnly = points.stream()
                .allMatch(point -> PointValueType.ANALOG.name().equals(point.valueType()));
        Resolution resolution = ResolutionPlan.choose(command.resolution(), analogOnly, range, command.maxPoints());
        while (resolution == Resolution.RAW) {
            RawAttempt attempt = queryRaw(points, command);
            if (!attempt.overflow()) {
                return new TimeSeriesResultView(ResolutionCodes.code(Resolution.RAW), attempt.series());
            }
            resolution = ResolutionPlan.escalateUntilWithin(ResolutionPlan.coarser(Resolution.RAW, analogOnly),
                    analogOnly, range, command.maxPoints());
        }
        return new TimeSeriesResultView(ResolutionCodes.code(resolution),
                queryBuckets(points, resolution, command));
    }

    private RawAttempt queryRaw(List<PointRef> points, TimeSeriesQueryCommand command) {
        int limit = command.maxPoints() + 1;
        List<PointSeriesView> series = new ArrayList<>(points.size());
        for (PointRef point : points) {
            PointValueType type = valueTypeOf(point);
            if (type == null) {
                continue;
            }
            List<TsValue> values = repository.queryRaw(point.id(), type,
                    command.fromMillis(), command.toMillis(), limit);
            if (values.size() > command.maxPoints()) {
                return new RawAttempt(true, List.of());
            }
            List<SeriesPointView> data = values.stream()
                    .map(value -> new SeriesPointView(value.tsMillis(), value.value(), value.quality()))
                    .toList();
            series.add(new PointSeriesView(point.id(), point.unit(), data));
        }
        return new RawAttempt(false, series);
    }

    private List<PointSeriesView> queryBuckets(List<PointRef> points, Resolution resolution,
            TimeSeriesQueryCommand command) {
        List<PointSeriesView> series = new ArrayList<>(points.size());
        for (PointRef point : points) {
            PointValueType type = valueTypeOf(point);
            if (type == null) {
                continue;
            }
            long from = command.fromMillis();
            long to = command.toMillis();
            List<SeriesPointView> data = switch (type.family()) {
                case ANALOG -> repository.queryAnalog(point.id(), resolution, from, to).stream()
                        .map(bucket -> new SeriesPointView(bucket.tsMillis(), command.aggregation().of(bucket),
                                QualityCodes.GOOD))
                        .toList();
                case DIGITAL -> repository.queryDigital(point.id(), resolution, from, to).stream()
                        .map(bucket -> new SeriesPointView(bucket.tsMillis(), bucket.last(), QualityCodes.GOOD))
                        .toList();
                case ACCUM -> repository.queryAccum(point.id(), resolution, from, to).stream()
                        .map(bucket -> new SeriesPointView(bucket.tsMillis(), command.aggregation().of(bucket),
                                QualityCodes.GOOD))
                        .toList();
            };
            series.add(new PointSeriesView(point.id(), point.unit(), data));
        }
        return series;
    }

    /** 值类型缺失或非法时跳过该曲线（点位表始终有值类型，这里只做防御）。 */
    private static PointValueType valueTypeOf(PointRef point) {
        if (point.valueType() == null) {
            return null;
        }
        try {
            return PointValueType.valueOf(point.valueType());
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private record RawAttempt(boolean overflow, List<PointSeriesView> series) {
    }
}
