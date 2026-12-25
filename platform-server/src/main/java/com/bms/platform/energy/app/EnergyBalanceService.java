package com.bms.platform.energy.app;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.bms.platform.energy.app.view.EnergyQueryView;
import com.bms.platform.energy.domain.EnergyQuality;
import com.bms.platform.energy.domain.MeterBalance;
import com.bms.platform.energy.infra.entity.EnergySettlementEntity;
import com.bms.platform.energy.infra.entity.MeterEntity;
import com.bms.platform.energy.infra.mapper.EnergySettlementMapper;
import com.bms.platform.energy.infra.mapper.MeterMapper;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;

/**
 * 总分表平衡检查（energy-calculation.md 第 9 节）。
 *
 * <p>损耗率超过上级表配置的 {@code loss_threshold_pct} 或为负数时标记异常，
 * 结果按能源类型汇总（contracts/openapi/energy.yaml 的 EnergyBalance）。
 */
@Service
public class EnergyBalanceService {

    private final MeterMapper meterMapper;

    private final EnergySettlementMapper settlementMapper;

    public EnergyBalanceService(MeterMapper meterMapper, EnergySettlementMapper settlementMapper) {
        this.meterMapper = meterMapper;
        this.settlementMapper = settlementMapper;
    }

    public EnergyQueryView.Balance balance(long projectId, LocalDate from, LocalDate to,
            String energyType) {
        List<MeterEntity> meters = meterMapper.selectList(new QueryWrapper<MeterEntity>()
                .eq("project_id", projectId).eq("deleted", false));
        List<MeterBalance.MeterNode> nodes = new ArrayList<>();
        for (MeterEntity meter : meters) {
            if (energyType != null && !energyType.isBlank() && !energyType.equals(meter.energyType)) {
                continue;
            }
            nodes.add(new MeterBalance.MeterNode(meter.id, meter.parentId, meter.energyType,
                    meter.lossThresholdPct));
        }
        List<EnergySettlementEntity> settlements = settlementMapper.selectList(
                new QueryWrapper<EnergySettlementEntity>()
                        .eq("project_id", projectId).between("stat_date", from, to));
        Map<Long, BigDecimal> usageByMeter = new LinkedHashMap<>();
        Map<Long, EnergyQuality> qualityByMeter = new LinkedHashMap<>();
        for (EnergySettlementEntity settlement : settlements) {
            usageByMeter.merge(settlement.meterId, settlement.usage, BigDecimal::add);
            qualityByMeter.merge(settlement.meterId, EnergyQuality.valueOf(settlement.quality),
                    EnergyQuality::worst);
        }
        List<MeterBalance.Row> rows = MeterBalance.check(nodes, usageByMeter, qualityByMeter);
        return new EnergyQueryView.Balance(aggregate(rows));
    }

    private List<EnergyQueryView.BalanceItem> aggregate(List<MeterBalance.Row> rows) {
        Map<String, Aggregate> byType = new LinkedHashMap<>();
        for (MeterBalance.Row row : rows) {
            Aggregate aggregate = byType.computeIfAbsent(row.energyType(), key -> new Aggregate());
            aggregate.totalUsage = aggregate.totalUsage.add(row.parentUsage());
            aggregate.sumOfChildren = aggregate.sumOfChildren.add(row.childrenUsage());
            aggregate.lossUsage = aggregate.lossUsage.add(row.loss());
            aggregate.quality = EnergyQuality.worst(aggregate.quality, row.quality());
            aggregate.anomaly |= row.anomaly();
        }
        List<EnergyQueryView.BalanceItem> items = new ArrayList<>();
        byType.forEach((energyType, aggregate) -> {
            BigDecimal lossRate = aggregate.totalUsage.signum() == 0 ? BigDecimal.ZERO
                    : aggregate.lossUsage.multiply(BigDecimal.valueOf(100))
                            .divide(aggregate.totalUsage, 2, RoundingMode.HALF_UP);
            items.add(new EnergyQueryView.BalanceItem(energyType, aggregate.totalUsage,
                    aggregate.sumOfChildren, aggregate.lossUsage, lossRate, aggregate.quality,
                    aggregate.anomaly));
        });
        return items;
    }

    private static final class Aggregate {

        private BigDecimal totalUsage = BigDecimal.ZERO;

        private BigDecimal sumOfChildren = BigDecimal.ZERO;

        private BigDecimal lossUsage = BigDecimal.ZERO;

        private EnergyQuality quality = EnergyQuality.COMPLETE;

        private boolean anomaly;
    }
}
