package com.bms.platform.energy.app;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.bms.platform.energy.infra.entity.EnergySettlementEntity;
import com.bms.platform.energy.infra.entity.EnergyTariffEntity;
import com.bms.platform.energy.infra.entity.MeterEntity;
import com.bms.platform.energy.infra.mapper.EnergySettlementMapper;
import com.bms.platform.energy.infra.mapper.EnergyTariffMapper;
import com.bms.platform.energy.infra.mapper.MeterMapper;
import com.bms.platform.iam.api.AuditTrail;
import com.bms.platform.shared.error.BizException;
import com.bms.platform.shared.id.SnowflakeIdGenerator;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 能耗费率与月度账单（M08）：费率按能源类型生效区间维护，账单按月实时汇总。
 *
 * <p>账单 = 计费表当月日结算用量 × 当月生效单价。账单不落表，费率调整不会改写历史账单。
 */
@Service
public class EnergyTariffService {

    private static final Set<String> ENERGY_TYPES =
            Set.of("ELEC", "WATER", "GAS", "COOLING", "HEATING", "STEAM");

    private final EnergyTariffMapper tariffMapper;

    private final MeterMapper meterMapper;

    private final EnergySettlementMapper settlementMapper;

    private final SnowflakeIdGenerator idGenerator;

    private final AuditTrail auditTrail;

    public EnergyTariffService(EnergyTariffMapper tariffMapper, MeterMapper meterMapper,
            EnergySettlementMapper settlementMapper, SnowflakeIdGenerator idGenerator,
            AuditTrail auditTrail) {
        this.tariffMapper = tariffMapper;
        this.meterMapper = meterMapper;
        this.settlementMapper = settlementMapper;
        this.idGenerator = idGenerator;
        this.auditTrail = auditTrail;
    }

    public record TariffCommand(String energyType, BigDecimal price, String currency,
            OffsetDateTime effectiveFrom, OffsetDateTime effectiveTo, String note) {
    }

    public record TariffView(long id, String energyType, BigDecimal price, String currency,
            OffsetDateTime effectiveFrom, OffsetDateTime effectiveTo, String note, Long createdBy) {
    }

    public record BillRow(long meterId, String code, String name, String energyType, String unit,
            BigDecimal usage, BigDecimal price, BigDecimal amount) {
    }

    public record BillTotal(String energyType, String unit, BigDecimal usage, BigDecimal amount) {
    }

    public record BillView(String month, List<BillRow> rows, List<BillTotal> totals,
            List<String> missingTariffMeters) {
    }

    public List<TariffView> list(long projectId, String energyType) {
        QueryWrapper<EnergyTariffEntity> wrapper = new QueryWrapper<EnergyTariffEntity>()
                .eq("project_id", projectId).orderByDesc("effective_from");
        if (energyType != null && !energyType.isBlank()) {
            wrapper.eq("energy_type", energyType);
        }
        return tariffMapper.selectList(wrapper).stream().map(EnergyTariffService::toView).toList();
    }

    @Transactional
    public TariffView create(long projectId, long userId, TariffCommand command) {
        validate(command);
        EnergyTariffEntity entity = new EnergyTariffEntity();
        entity.id = idGenerator.nextId();
        entity.projectId = projectId;
        entity.createdBy = userId;
        entity.createdAt = OffsetDateTime.now();
        apply(entity, command);
        tariffMapper.insert(entity);
        auditTrail.record("nrg:tariff:create", "POST /api/v1/tariffs",
                Map.of("tariffId", entity.id, "energyType", entity.energyType));
        return toView(entity);
    }

    @Transactional
    public TariffView update(long projectId, long userId, long id, TariffCommand command) {
        validate(command);
        EnergyTariffEntity entity = require(projectId, id);
        apply(entity, command);
        entity.updatedAt = OffsetDateTime.now();
        tariffMapper.updateById(entity);
        auditTrail.record("nrg:tariff:update", "PUT /api/v1/tariffs/" + id,
                Map.of("tariffId", id, "energyType", entity.energyType));
        return toView(entity);
    }

    /** 月度账单：计费表 + 当月日结算 + 生效费率。 */
    public BillView bill(long projectId, YearMonth month) {
        LocalDate from = month.atDay(1);
        LocalDate to = month.atEndOfMonth();
        ZoneId zone = ZoneId.systemDefault();
        OffsetDateTime monthStart = from.atStartOfDay(zone).toOffsetDateTime();
        OffsetDateTime monthEnd = to.plusDays(1).atStartOfDay(zone).toOffsetDateTime();

        List<MeterEntity> meters = meterMapper.selectList(new QueryWrapper<MeterEntity>()
                .eq("project_id", projectId).eq("deleted", false).eq("is_billing", true)
                .orderByAsc("code"));
        Map<Long, BigDecimal> usageByMeter = usage(projectId, from, to);
        List<EnergyTariffEntity> tariffs = tariffMapper.selectList(
                new QueryWrapper<EnergyTariffEntity>().eq("project_id", projectId)
                        .orderByDesc("effective_from"));

        List<BillRow> rows = new ArrayList<>();
        Map<String, BillTotal> totals = new LinkedHashMap<>();
        List<String> missing = new ArrayList<>();
        for (MeterEntity meter : meters) {
            BigDecimal usage = usageByMeter.getOrDefault(meter.id, BigDecimal.ZERO)
                    .setScale(2, RoundingMode.HALF_UP);
            EnergyTariffEntity tariff = effective(tariffs, meter.energyType, monthStart, monthEnd);
            if (tariff == null) {
                rows.add(new BillRow(meter.id, meter.code, meter.name, meter.energyType, meter.unit, usage,
                        null, null));
                missing.add(meter.code + " " + meter.name);
                totals.merge(meter.energyType,
                        new BillTotal(meter.energyType, meter.unit, usage, BigDecimal.ZERO),
                        EnergyTariffService::merge);
                continue;
            }
            BigDecimal amount = usage.multiply(tariff.price).setScale(2, RoundingMode.HALF_UP);
            rows.add(new BillRow(meter.id, meter.code, meter.name, meter.energyType, meter.unit, usage,
                    tariff.price, amount));
            totals.merge(meter.energyType,
                    new BillTotal(meter.energyType, meter.unit, usage, amount),
                    EnergyTariffService::merge);
        }
        return new BillView(from.toString().substring(0, 7), rows, List.copyOf(totals.values()),
                missing);
    }

    private static BillTotal merge(BillTotal left, BillTotal right) {
        return new BillTotal(left.energyType(), left.unit(), left.usage().add(right.usage()),
                left.amount().add(right.amount()));
    }

    /** 当月生效的费率：生效时间不晚于月末，且未在月初前截止；有多条时取最新一条。 */
    private static EnergyTariffEntity effective(List<EnergyTariffEntity> tariffs, String energyType,
            OffsetDateTime monthStart, OffsetDateTime monthEnd) {
        for (EnergyTariffEntity tariff : tariffs) {
            if (!tariff.energyType.equals(energyType)) {
                continue;
            }
            if (tariff.effectiveFrom != null && !tariff.effectiveFrom.isBefore(monthEnd)) {
                continue;
            }
            if (tariff.effectiveTo != null && !tariff.effectiveTo.isAfter(monthStart)) {
                continue;
            }
            return tariff;
        }
        return null;
    }

    private Map<Long, BigDecimal> usage(long projectId, LocalDate from, LocalDate to) {
        List<EnergySettlementEntity> settlements = settlementMapper.selectList(
                new QueryWrapper<EnergySettlementEntity>().eq("project_id", projectId)
                        .between("stat_date", from, to));
        Map<Long, BigDecimal> usage = new java.util.HashMap<>();
        for (EnergySettlementEntity settlement : settlements) {
            BigDecimal value = settlement.usage == null ? BigDecimal.ZERO : settlement.usage;
            usage.merge(settlement.meterId, value, BigDecimal::add);
        }
        return usage;
    }

    private EnergyTariffEntity require(long projectId, long id) {
        EnergyTariffEntity entity = tariffMapper.selectOne(new QueryWrapper<EnergyTariffEntity>()
                .eq("project_id", projectId).eq("id", id));
        if (entity == null) {
            throw BizException.notFound("费率不存在");
        }
        return entity;
    }

    private static void validate(TariffCommand command) {
        if (command.energyType() == null || !ENERGY_TYPES.contains(command.energyType())) {
            throw BizException.invalidArgument("能源类型不合法");
        }
        if (command.price() == null || command.price().signum() < 0) {
            throw BizException.invalidArgument("单价必须大于等于 0");
        }
        if (command.effectiveFrom() == null) {
            throw BizException.invalidArgument("必须填写生效时间");
        }
        if (command.effectiveTo() != null
                && !command.effectiveTo().isAfter(command.effectiveFrom())) {
            throw BizException.invalidArgument("失效时间必须晚于生效时间");
        }
    }

    private static void apply(EnergyTariffEntity entity, TariffCommand command) {
        entity.energyType = command.energyType();
        entity.price = command.price();
        entity.currency = command.currency() == null || command.currency().isBlank() ? "CNY"
                : command.currency();
        entity.effectiveFrom = command.effectiveFrom();
        entity.effectiveTo = command.effectiveTo();
        entity.note = command.note();
    }

    private static TariffView toView(EnergyTariffEntity entity) {
        return new TariffView(entity.id, entity.energyType, entity.price, entity.currency,
                entity.effectiveFrom, entity.effectiveTo, entity.note, entity.createdBy);
    }
}
