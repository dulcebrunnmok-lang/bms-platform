package com.bms.platform.energy.app;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.bms.platform.asset.api.ProjectLookup;
import com.bms.platform.energy.domain.CarbonCalculator;
import com.bms.platform.energy.domain.DailySettlementCalculator;
import com.bms.platform.energy.domain.DimensionAllocation;
import com.bms.platform.energy.domain.DimensionSummaryCalculator;
import com.bms.platform.energy.domain.EnergyQuality;
import com.bms.platform.energy.domain.MeterDailyUsage;
import com.bms.platform.energy.domain.MeterTopology;
import com.bms.platform.energy.infra.EnergyCalculationProperties;
import com.bms.platform.energy.infra.entity.EnergySettlementEntity;
import com.bms.platform.energy.infra.entity.EnergySummaryEntity;
import com.bms.platform.energy.infra.entity.MeterAllocationEntity;
import com.bms.platform.energy.infra.entity.MeterEntity;
import com.bms.platform.energy.infra.mapper.EnergySettlementMapper;
import com.bms.platform.energy.infra.mapper.EnergySummaryMapper;
import com.bms.platform.energy.infra.mapper.MeterAllocationMapper;
import com.bms.platform.energy.infra.mapper.MeterMapper;
import com.bms.platform.shared.id.SnowflakeIdGenerator;
import com.bms.platform.shared.tenant.TenantIgnore;
import com.bms.platform.timeseries.api.EnergyHour;
import com.bms.platform.timeseries.api.EnergyUsageStore;
import com.bms.platform.timeseries.api.QualityCodes;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 维度日汇总（energy-calculation.md 8.1、8.2；domain-model.md 8.6）。
 *
 * <p>日结算完成后按“项目 + 日期”重算全部维度，写入 {@code energy_summary_daily}；
 * 同一日期重复计算先删除再写入，保证幂等。没有分摊规则的用量计入“未分配”，
 * 从而各维度总量与项目总用量一致。
 */
@Service
public class EnergySummaryService {

    private static final long HOUR_MILLIS = 3_600_000L;

    private final MeterMapper meterMapper;

    private final MeterAllocationMapper allocationMapper;

    private final EnergySettlementMapper settlementMapper;

    private final EnergySummaryMapper summaryMapper;

    private final CarbonFactorResolver carbonFactorResolver;

    private final ProjectLookup projectLookup;

    private final EnergyUsageStore energyUsageStore;

    private final EnergyCalculationProperties properties;

    private final SnowflakeIdGenerator idGenerator;

    public EnergySummaryService(MeterMapper meterMapper, MeterAllocationMapper allocationMapper,
            EnergySettlementMapper settlementMapper, EnergySummaryMapper summaryMapper,
            CarbonFactorResolver carbonFactorResolver, ProjectLookup projectLookup,
            EnergyUsageStore energyUsageStore, EnergyCalculationProperties properties,
            SnowflakeIdGenerator idGenerator) {
        this.meterMapper = meterMapper;
        this.allocationMapper = allocationMapper;
        this.settlementMapper = settlementMapper;
        this.summaryMapper = summaryMapper;
        this.carbonFactorResolver = carbonFactorResolver;
        this.projectLookup = projectLookup;
        this.energyUsageStore = energyUsageStore;
        this.properties = properties;
        this.idGenerator = idGenerator;
    }

    /** 重算某一天的维度汇总（日结算完成后、人工修正后调用）。 */
    @Transactional
    public List<EnergySummaryEntity> recalculate(long projectId, LocalDate date) {
        return TenantIgnore.call(() -> recalculateInternal(projectId, date));
    }

    /** 读取日期区间内的汇总行。 */
    public List<EnergySummaryEntity> rows(long projectId, LocalDate from, LocalDate to) {
        return summaryMapper.selectList(new QueryWrapper<EnergySummaryEntity>()
                .eq("project_id", projectId).between("stat_date", from, to)
                .orderByAsc("stat_date"));
    }

    /** 项目时区。 */
    public ZoneId zone(long projectId) {
        return projectLookup.timezone(projectId);
    }

    /**
     * 按小时汇总（查询 HOUR 粒度使用）：从 {@code st_energy_1h} 读取参与汇总的计量表小时用量。
     */
    public List<HourlySummary> hourly(long projectId, Instant from, Instant to) {
        return TenantIgnore.call(() -> {
            List<MeterEntity> meters = enabledMeters(projectId);
            Set<Long> summaryIds = summaryMeterIds(projectId, meters);
            List<DimensionAllocation> allocations = allocations(projectId);
            Map<Long, List<EnergyHour>> hoursByMeter = new LinkedHashMap<>();
            for (MeterEntity meter : meters) {
                if (summaryIds.contains(meter.id)) {
                    hoursByMeter.put(meter.id,
                            energyUsageStore.queryHourly(meter.id, from.toEpochMilli(), to.toEpochMilli()));
                }
            }
            Map<String, Optional<CarbonCalculator.Factor>> factors = new HashMap<>();
            List<HourlySummary> rows = new ArrayList<>();
            long fromMillis = from.toEpochMilli();
            for (long hour = fromMillis; hour < to.toEpochMilli(); hour += HOUR_MILLIS) {
                List<MeterDailyUsage> usages = hourlyUsages(meters, summaryIds, hoursByMeter, hour);
                if (usages.isEmpty()) {
                    continue;
                }
                Instant hourStart = Instant.ofEpochMilli(hour);
                int year = hourStart.atZone(projectLookup.timezone(projectId)).getYear();
                for (DimensionSummaryCalculator.SummaryRow row : DimensionSummaryCalculator.summarize(
                        Long.toString(projectId), usages, allocations, hourStart)) {
                    Optional<CarbonCalculator.Factor> factor = factor(factors, projectId, row.energyType(),
                            year);
                    BigDecimal carbon = factor
                            .map(value -> CarbonCalculator.carbonKg(row.usage(), value.value(), value.unit()))
                            .orElse(BigDecimal.ZERO);
                    rows.add(new HourlySummary(hour, row, carbon,
                            factor.map(CarbonCalculator.Factor::stale).orElse(false)));
                }
            }
            return rows;
        });
    }

    /** 小时汇总结果。 */
    public record HourlySummary(long hourStartMillis, DimensionSummaryCalculator.SummaryRow row,
            BigDecimal carbonKg, boolean factorStale) {
    }

    private List<EnergySummaryEntity> recalculateInternal(long projectId, LocalDate date) {
        ZoneId zone = projectLookup.timezone(projectId);
        Instant dayStart = DailySettlementCalculator.dayBounds(date, zone).start();
        List<MeterEntity> meters = enabledMeters(projectId);
        Set<Long> summaryIds = summaryMeterIds(projectId, meters);
        List<DimensionAllocation> allocations = allocations(projectId);
        Map<Long, MeterEntity> byId = new LinkedHashMap<>();
        meters.forEach(meter -> byId.put(meter.id, meter));

        List<EnergySettlementEntity> settlements = settlementMapper.selectList(
                new QueryWrapper<EnergySettlementEntity>()
                        .eq("project_id", projectId).eq("stat_date", date));
        List<MeterDailyUsage> usages = new ArrayList<>();
        for (EnergySettlementEntity settlement : settlements) {
            MeterEntity meter = byId.get(settlement.meterId);
            if (meter == null || !summaryIds.contains(settlement.meterId)) {
                continue;
            }
            usages.add(new MeterDailyUsage(settlement.meterId, meter.energyType, meter.categoryCode,
                    settlement.usage, EnergyQuality.valueOf(settlement.quality)));
        }

        List<EnergySummaryEntity> entities = new ArrayList<>();
        Map<String, Optional<CarbonCalculator.Factor>> factors = new HashMap<>();
        OffsetDateTime now = OffsetDateTime.now();
        for (DimensionSummaryCalculator.SummaryRow row : DimensionSummaryCalculator.summarize(
                Long.toString(projectId), usages, allocations, dayStart)) {
            Optional<CarbonCalculator.Factor> factor = factor(factors, projectId, row.energyType(),
                    date.getYear());
            EnergySummaryEntity entity = new EnergySummaryEntity();
            entity.id = idGenerator.nextId();
            entity.projectId = projectId;
            entity.statDate = date;
            entity.dimKind = row.dimKind();
            entity.dimId = row.dimId();
            entity.energyType = row.energyType();
            entity.usage = row.usage();
            entity.carbonKg = factor
                    .map(value -> CarbonCalculator.carbonKg(row.usage(), value.value(), value.unit()))
                    .orElse(BigDecimal.ZERO);
            entity.quality = row.quality() == null ? EnergyQuality.INCOMPLETE.name() : row.quality().name();
            entity.factorYear = factor.map(CarbonCalculator.Factor::year).orElse(null);
            entity.factorStale = factor.map(CarbonCalculator.Factor::stale).orElse(false);
            entity.createdAt = now;
            entity.updatedAt = now;
            entities.add(entity);
        }

        summaryMapper.delete(new QueryWrapper<EnergySummaryEntity>()
                .eq("project_id", projectId).eq("stat_date", date));
        entities.forEach(summaryMapper::insert);
        return entities;
    }

    private List<MeterDailyUsage> hourlyUsages(List<MeterEntity> meters, Set<Long> summaryIds,
            Map<Long, List<EnergyHour>> hoursByMeter, long hour) {
        List<MeterDailyUsage> usages = new ArrayList<>();
        for (MeterEntity meter : meters) {
            if (!summaryIds.contains(meter.id)) {
                continue;
            }
            BigDecimal usage = BigDecimal.ZERO;
            EnergyQuality quality = EnergyQuality.COMPLETE;
            boolean found = false;
            for (EnergyHour item : hoursByMeter.getOrDefault(meter.id, List.of())) {
                if (item.hourStartMillis() != hour) {
                    continue;
                }
                found = true;
                usage = usage.add(BigDecimal.valueOf(item.usage()));
                quality = EnergyQuality.worst(quality, qualityOf(item.quality()));
            }
            if (found) {
                usages.add(new MeterDailyUsage(meter.id, meter.energyType, meter.categoryCode, usage, quality));
            }
        }
        return usages;
    }

    private static EnergyQuality qualityOf(int qualityCode) {
        if ((qualityCode & QualityCodes.MANUAL) != 0) {
            return EnergyQuality.MANUAL;
        }
        if ((qualityCode & QualityCodes.ESTIMATED) != 0) {
            return EnergyQuality.ESTIMATED;
        }
        return EnergyQuality.COMPLETE;
    }

    private Optional<CarbonCalculator.Factor> factor(Map<String, Optional<CarbonCalculator.Factor>> cache,
            long projectId, String energyType, int year) {
        String key = energyType + "|" + year;
        return cache.computeIfAbsent(key, ignored -> carbonFactorResolver.resolve(projectId, energyType,
                properties.getGridRegion(), year));
    }

    private List<MeterEntity> enabledMeters(long projectId) {
        return meterMapper.selectList(new QueryWrapper<MeterEntity>()
                .eq("project_id", projectId).eq("deleted", false).eq("enabled", true));
    }

    private Set<Long> summaryMeterIds(long projectId, List<MeterEntity> meters) {
        Set<Long> ids = new LinkedHashSet<>();
        Map<Long, Long> parentById = new LinkedHashMap<>();
        for (MeterEntity meter : meters) {
            ids.add(meter.id);
            parentById.put(meter.id, meter.parentId);
        }
        Set<Long> withAllocation = new LinkedHashSet<>();
        for (MeterAllocationEntity allocation : allocationMapper.selectList(
                new QueryWrapper<MeterAllocationEntity>().eq("project_id", projectId))) {
            withAllocation.add(allocation.meterId);
        }
        return MeterTopology.summaryMeterIds(ids, parentById::get, withAllocation);
    }

    private List<DimensionAllocation> allocations(long projectId) {
        return allocationMapper.selectList(new QueryWrapper<MeterAllocationEntity>()
                        .eq("project_id", projectId))
                .stream()
                .map(item -> new DimensionAllocation(item.meterId, item.targetKind, item.targetId,
                        item.coefficient, item.effectiveFrom.toInstant(),
                        item.effectiveTo == null ? null : item.effectiveTo.toInstant()))
                .toList();
    }
}
