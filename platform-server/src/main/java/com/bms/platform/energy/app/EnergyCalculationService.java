package com.bms.platform.energy.app;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.bms.platform.asset.api.ProjectLookup;
import com.bms.platform.energy.domain.DailySettlement;
import com.bms.platform.energy.domain.DailySettlementCalculator;
import com.bms.platform.energy.domain.DataAnomaly;
import com.bms.platform.energy.domain.EnergyQuality;
import com.bms.platform.energy.domain.HourlyUsage;
import com.bms.platform.energy.domain.MeterCalculation;
import com.bms.platform.energy.domain.MeterRatio;
import com.bms.platform.energy.domain.MeterReading;
import com.bms.platform.energy.domain.MeterReplacement;
import com.bms.platform.energy.domain.UsageFiller;
import com.bms.platform.energy.domain.UsageProfile;
import com.bms.platform.energy.domain.VirtualMeterCalculator;
import com.bms.platform.energy.infra.EnergyCalculationProperties;
import com.bms.platform.energy.infra.entity.MeterEntity;
import com.bms.platform.energy.infra.entity.MeterRatioEntity;
import com.bms.platform.energy.infra.entity.MeterReplacementEntity;
import com.bms.platform.energy.infra.mapper.MeterMapper;
import com.bms.platform.energy.infra.mapper.MeterRatioMapper;
import com.bms.platform.energy.infra.mapper.MeterReplacementMapper;
import com.bms.platform.shared.tenant.TenantIgnore;
import com.bms.platform.timeseries.api.EnergyHour;
import com.bms.platform.timeseries.api.EnergyUsageStore;
import com.bms.platform.timeseries.api.PointValueType;
import com.bms.platform.timeseries.api.QualityCodes;
import com.bms.platform.timeseries.api.TimeSeriesRepository;
import com.bms.platform.timeseries.api.TsValue;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;

/**
 * 能耗计算引擎（energy-calculation.md）：小时用量 → 虚拟表 → 日结算。
 *
 * <p>计算任务是系统级任务，没有租户上下文，因此显式按项目过滤并豁免多租户插件
 * （{@link TenantIgnore}）；所有写入都是幂等的，可重复执行。
 */
@Service
public class EnergyCalculationService {

    private static final long HOUR_MILLIS = MeterCalculation.HOUR_MILLIS;

    private static final long WEEK_MILLIS = 7 * 24 * HOUR_MILLIS;

    private final MeterMapper meterMapper;

    private final MeterRatioMapper ratioMapper;

    private final MeterReplacementMapper replacementMapper;

    private final EnergyUsageStore energyUsageStore;

    private final TimeSeriesRepository timeSeriesRepository;

    private final ProjectLookup projectLookup;

    private final EnergyCalculationProperties properties;

    private final EnergySettlementService settlementService;

    private final EnergySummaryService summaryService;

    public EnergyCalculationService(MeterMapper meterMapper, MeterRatioMapper ratioMapper,
            MeterReplacementMapper replacementMapper, EnergyUsageStore energyUsageStore,
            TimeSeriesRepository timeSeriesRepository, ProjectLookup projectLookup,
            EnergyCalculationProperties properties, EnergySettlementService settlementService,
            EnergySummaryService summaryService) {
        this.meterMapper = meterMapper;
        this.ratioMapper = ratioMapper;
        this.replacementMapper = replacementMapper;
        this.energyUsageStore = energyUsageStore;
        this.timeSeriesRepository = timeSeriesRepository;
        this.projectLookup = projectLookup;
        this.properties = properties;
        this.settlementService = settlementService;
        this.summaryService = summaryService;
    }

    /**
     * 小时计算（调度任务每小时第 10 分钟调用）：计算上一小时的全部计量表。
     */
    public List<MeterHourlyResult> calculateHour(long projectId, Instant hourStart) {
        return TenantIgnore.call(() -> {
            Instant hourEnd = hourStart.plusMillis(HOUR_MILLIS);
            List<MeterEntity> meters = enabledMeters(projectId);
            List<MeterHourlyResult> results = new ArrayList<>();
            Map<String, List<HourlyUsage>> baseUsages = new LinkedHashMap<>();
            for (MeterEntity meter : meters) {
                if (!isPhysical(meter)) {
                    continue;
                }
                MeterHourlyResult result = calculateMeter(projectId, meter, hourStart, hourEnd);
                results.add(result);
                baseUsages.put(meter.code, result.hours());
            }
            calculateVirtual(projectId, meters, baseUsages);
            return results;
        });
    }

    /**
     * 计算一个物理计量表在整小时区间内的小时用量并写入 {@code st_energy_1h}。
     *
     * <p>区间两端各多读 2 小时原始读数，用于整点插值（energy-calculation.md 第 2 节）。
     */
    public MeterHourlyResult calculateMeter(long projectId, MeterEntity meter, Instant fromHour, Instant toHour) {
        long from = fromHour.toEpochMilli();
        long to = toHour.toEpochMilli();
        List<MeterRatio> ratios = loadRatios(projectId, meter.id, from, to);
        List<MeterReplacement> replacements = loadReplacements(projectId, meter.id, from, to);
        List<MeterReading> readings = loadReadings(meter.pointId, from, to);
        MeterCalculation.Result calculated = MeterCalculation.calculate(
                new MeterCalculation.Spec(meter.id, meter.rolloverValue, meter.maxHourlyUsage, ratios, replacements),
                readings, from, to);
        UsageFiller.FillResult filled = UsageFiller.fill(calculated.hours(), calculated.boundaries(), ratios,
                profile(meter.id), properties.getMaxGapHours());
        writeHours(projectId, meter.id, filled.hours());
        List<DataAnomaly> anomalies = new ArrayList<>(calculated.anomalies());
        anomalies.addAll(filled.anomalies());
        return new MeterHourlyResult(meter.id, filled.hours(), calculated.boundaries(),
                calculated.ratioVersionIds(), calculated.replacementIds(), filled.windows(), anomalies,
                calculated.startReading(), calculated.endReading());
    }

    /**
     * 日结算（调度任务在项目时区每天 01:30 调用）：计算并结算指定日期。
     */
    public List<DailySettlement> settleDay(long projectId, LocalDate date) {
        return TenantIgnore.call(() -> settleDayInternal(projectId, date));
    }

    /** 结算多天（补传重算使用）。 */
    public void settleDays(long projectId, Collection<LocalDate> dates) {
        TenantIgnore.run(() -> dates.forEach(date -> settleDayInternal(projectId, date)));
    }

    /**
     * 重算一个表在指定区间的小时用量，并结算受影响的日期（补传数据到达后由重算队列触发）。
     */
    public void recalculateRange(long projectId, MeterEntity meter, Instant fromHour, Instant toHour) {
        TenantIgnore.run(() -> {
            calculateMeter(projectId, meter, fromHour, toHour);
            List<MeterEntity> meters = enabledMeters(projectId);
            ZoneId zone = projectLookup.timezone(projectId);
            for (long hour = fromHour.toEpochMilli(); hour < toHour.toEpochMilli(); hour += HOUR_MILLIS) {
                calculateVirtual(projectId, meters, storedPhysicalHours(projectId, meters, hour));
            }
            for (LocalDate date : datesBetween(fromHour, toHour, zone)) {
                settleDayInternal(projectId, date);
            }
        });
    }

    private List<DailySettlement> settleDayInternal(long projectId, LocalDate date) {
        ZoneId zone = projectLookup.timezone(projectId);
        DailySettlementCalculator.DayBounds bounds = DailySettlementCalculator.dayBounds(date, zone);
        Instant dayStart = bounds.start();
        Instant dayEnd = bounds.end();
        List<MeterEntity> meters = enabledMeters(projectId);
        Map<String, List<HourlyUsage>> baseUsages = new LinkedHashMap<>();
        List<DailySettlement> settlements = new ArrayList<>();
        for (MeterEntity meter : meters) {
            if (!isPhysical(meter)) {
                continue;
            }
            MeterHourlyResult result = calculateMeter(projectId, meter, dayStart, dayEnd);
            baseUsages.put(meter.code, result.hours());
            DailySettlement settlement = DailySettlementCalculator.settle(meter.id, date, zone, result.hours(),
                    result.startReading(), result.endReading(), result.ratioVersionIds(),
                    result.replacementIds(), result.fillWindows(), result.anomalies());
            settlementService.save(projectId, meter.id, settlement);
            settlements.add(settlement);
        }
        List<VirtualMeterCalculator.VirtualMeter> virtualMeters = virtualMeters(meters);
        if (!virtualMeters.isEmpty()) {
            VirtualMeterCalculator.Result virtual = VirtualMeterCalculator.calculate(virtualMeters, baseUsages);
            virtual.hoursByMeterId().forEach((meterId, hours) -> writeHours(projectId, meterId, hours));
            long dayStartMillis = dayStart.toEpochMilli();
            long dayEndMillis = dayEnd.toEpochMilli();
            for (VirtualMeterCalculator.VirtualMeter meter : virtualMeters) {
                List<HourlyUsage> hours = virtual.hoursByMeterId().get(meter.meterId());
                if (hours == null || hours.isEmpty()) {
                    continue;
                }
                List<DataAnomaly> anomalies = virtual.anomalies().stream()
                        .filter(item -> item.hourStartMillis() >= dayStartMillis
                                && item.hourStartMillis() < dayEndMillis)
                        .toList();
                DailySettlement settlement = DailySettlementCalculator.settle(meter.meterId(), date, zone, hours,
                        null, null, List.of(), List.of(), List.of(), anomalies);
                settlementService.save(projectId, meter.meterId(), settlement);
                settlements.add(settlement);
            }
        }
        // 日结算完成后生成维度汇总（energy-calculation.md 第 10 节）。
        summaryService.recalculate(projectId, date);
        return settlements;
    }

    /** 虚拟表计算并写入小时用量；返回每小时结果。 */
    private Map<Long, List<HourlyUsage>> calculateVirtual(long projectId, List<MeterEntity> meters,
            Map<String, List<HourlyUsage>> baseUsages) {
        List<VirtualMeterCalculator.VirtualMeter> virtualMeters = virtualMeters(meters);
        if (virtualMeters.isEmpty()) {
            return Map.of();
        }
        VirtualMeterCalculator.Result result = VirtualMeterCalculator.calculate(virtualMeters, baseUsages);
        result.hoursByMeterId().forEach((meterId, hours) -> writeHours(projectId, meterId, hours));
        return result.hoursByMeterId();
    }

    /** 从时序库读回各物理表在某一小时的用量，供虚拟表重算使用。 */
    private Map<String, List<HourlyUsage>> storedPhysicalHours(long projectId, List<MeterEntity> meters, long hour) {
        Map<String, List<HourlyUsage>> usages = new LinkedHashMap<>();
        for (MeterEntity meter : meters) {
            if (!isPhysical(meter)) {
                continue;
            }
            List<EnergyHour> stored = energyUsageStore.queryHourly(meter.id, hour, hour + HOUR_MILLIS);
            if (stored.isEmpty()) {
                usages.put(meter.code, List.of(HourlyUsage.missingHour(hour)));
            } else {
                EnergyHour energyHour = stored.get(0);
                usages.put(meter.code, List.of(new HourlyUsage(hour, energyHour.usage(),
                        qualityOf(energyHour.quality()))));
            }
        }
        return usages;
    }

    private void writeHours(long projectId, long meterId, List<HourlyUsage> hours) {
        List<EnergyHour> rows = new ArrayList<>(hours.size());
        for (HourlyUsage hour : hours) {
            if (hour.missing()) {
                continue;
            }
            rows.add(new EnergyHour(hour.hourStartMillis(), hour.usage(), qualityCode(hour.quality())));
        }
        if (!rows.isEmpty()) {
            energyUsageStore.writeHourly(projectId, meterId, rows);
        }
    }

    private List<MeterEntity> enabledMeters(long projectId) {
        return meterMapper.selectList(new QueryWrapper<MeterEntity>()
                .eq("project_id", projectId).eq("deleted", false).eq("enabled", true).orderByAsc("code"));
    }

    private List<VirtualMeterCalculator.VirtualMeter> virtualMeters(List<MeterEntity> meters) {
        List<VirtualMeterCalculator.VirtualMeter> virtuals = new ArrayList<>();
        for (MeterEntity meter : meters) {
            if ("VIRTUAL".equals(meter.meterKind) && meter.formula != null && !meter.formula.isBlank()) {
                virtuals.add(new VirtualMeterCalculator.VirtualMeter(meter.id, meter.code, meter.formula));
            }
        }
        return virtuals;
    }

    private List<MeterReading> loadReadings(Long pointId, long from, long to) {
        if (pointId == null) {
            return List.of();
        }
        long margin = properties.getReadMarginHours() * HOUR_MILLIS;
        List<TsValue> values = timeSeriesRepository.queryRaw(pointId, PointValueType.ACCUM,
                from - margin, to + margin);
        return values.stream()
                .filter(value -> QualityCodes.isCounted(value.quality()))
                .map(value -> new MeterReading(value.tsMillis(), value.value()))
                .sorted(Comparator.comparingLong(MeterReading::tsMillis))
                .toList();
    }

    private List<MeterRatio> loadRatios(long projectId, long meterId, long from, long to) {
        OffsetDateTime fromTime = Instant.ofEpochMilli(from).atOffset(ZoneOffset.UTC);
        OffsetDateTime toTime = Instant.ofEpochMilli(to).atOffset(ZoneOffset.UTC);
        return ratioMapper.selectList(new QueryWrapper<MeterRatioEntity>()
                        .eq("project_id", projectId).eq("meter_id", meterId)
                        .le("effective_from", toTime)
                        .and(wrapper -> wrapper.isNull("effective_to").or().gt("effective_to", fromTime)))
                .stream()
                .map(entity -> new MeterRatio(entity.id, entity.multiplier.doubleValue(),
                        entity.effectiveFrom.toInstant().toEpochMilli(),
                        entity.effectiveTo == null ? null : entity.effectiveTo.toInstant().toEpochMilli()))
                .toList();
    }

    private List<MeterReplacement> loadReplacements(long projectId, long meterId, long from, long to) {
        return replacementMapper.selectList(new QueryWrapper<MeterReplacementEntity>()
                        .eq("project_id", projectId).eq("meter_id", meterId)
                        .ge("replaced_at", Instant.ofEpochMilli(from).atOffset(ZoneOffset.UTC))
                        .lt("replaced_at", Instant.ofEpochMilli(to).atOffset(ZoneOffset.UTC)))
                .stream()
                .map(entity -> new MeterReplacement(entity.id, entity.replacedAt.toInstant().toEpochMilli(),
                        entity.oldFinalReading == null ? 0 : entity.oldFinalReading,
                        entity.newInitialReading == null ? 0 : entity.newInitialReading))
                .toList();
    }

    /**
     * 历史曲线权重（5.1）：最近 {@code profile-weeks} 周同一星期几、同一小时的平均用量。
     */
    private UsageProfile profile(long meterId) {
        int weeks = properties.getProfileWeeks();
        int minWeeks = properties.getMinProfileWeeks();
        return hourStarts -> {
            if (hourStarts.isEmpty()) {
                return new double[0];
            }
            long min = hourStarts.stream().mapToLong(Long::longValue).min().orElseThrow();
            long max = hourStarts.stream().mapToLong(Long::longValue).max().orElseThrow();
            List<EnergyHour> history = energyUsageStore.queryHourly(meterId,
                    min - (long) weeks * WEEK_MILLIS, max - WEEK_MILLIS + HOUR_MILLIS);
            Map<Long, Double> usageByHour = new HashMap<>();
            for (EnergyHour hour : history) {
                usageByHour.put(hour.hourStartMillis(), hour.usage());
            }
            double[] weights = new double[hourStarts.size()];
            for (int index = 0; index < hourStarts.size(); index++) {
                double sum = 0;
                int found = 0;
                for (int week = 1; week <= weeks; week++) {
                    Double usage = usageByHour.get(hourStarts.get(index) - (long) week * WEEK_MILLIS);
                    if (usage != null && usage >= 0) {
                        sum += usage;
                        found++;
                    }
                }
                if (found < minWeeks) {
                    return null;
                }
                weights[index] = sum / found;
            }
            return weights;
        };
    }

    private static Set<LocalDate> datesBetween(Instant from, Instant to, ZoneId zone) {
        Set<LocalDate> dates = new LinkedHashSet<>();
        LocalDate last = to.minusMillis(1).atZone(zone).toLocalDate();
        LocalDate cursor = from.atZone(zone).toLocalDate();
        while (!cursor.isAfter(last)) {
            dates.add(cursor);
            cursor = cursor.plusDays(1);
        }
        return dates;
    }

    private static boolean isPhysical(MeterEntity meter) {
        return "PHYSICAL".equals(meter.meterKind) && meter.pointId != null;
    }

    private static int qualityCode(EnergyQuality quality) {
        return switch (quality) {
            case COMPLETE -> QualityCodes.GOOD;
            case ESTIMATED -> QualityCodes.ESTIMATED;
            case MANUAL -> QualityCodes.MANUAL;
            case INCOMPLETE -> QualityCodes.STALE;
        };
    }

    private static EnergyQuality qualityOf(int qualityCode) {
        if ((qualityCode & QualityCodes.ESTIMATED) != 0) {
            return EnergyQuality.ESTIMATED;
        }
        if ((qualityCode & QualityCodes.MANUAL) != 0) {
            return EnergyQuality.MANUAL;
        }
        if (!QualityCodes.isCounted(qualityCode)) {
            return EnergyQuality.INCOMPLETE;
        }
        return EnergyQuality.COMPLETE;
    }
}
