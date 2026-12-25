package com.bms.platform.energy.app;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.bms.platform.energy.api.EnergyErrorCode;
import com.bms.platform.energy.app.view.EnergyQueryView;
import com.bms.platform.energy.domain.DailySettlement;
import com.bms.platform.energy.domain.EnergyQuality;
import com.bms.platform.energy.infra.entity.EnergySettlementDiffEntity;
import com.bms.platform.energy.infra.entity.EnergySettlementEntity;
import com.bms.platform.energy.infra.mapper.EnergySettlementDiffMapper;
import com.bms.platform.energy.infra.mapper.EnergySettlementMapper;
import com.bms.platform.shared.error.BizException;
import com.bms.platform.shared.id.SnowflakeIdGenerator;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 日结算的保存与人工修正（energy-calculation.md 第 7、10、11 节）。
 *
 * <p>幂等：同一表同一天重复计算只更新同一条记录，{@code calc_version} 加 1；
 * 已被人工修正的记录不覆盖，而是生成待审核的差异记录（domain-model 不变量 12）。
 */
@Service
public class EnergySettlementService {

    private final EnergySettlementMapper settlementMapper;

    private final EnergySettlementDiffMapper diffMapper;

    private final SnowflakeIdGenerator idGenerator;

    public EnergySettlementService(EnergySettlementMapper settlementMapper,
            EnergySettlementDiffMapper diffMapper, SnowflakeIdGenerator idGenerator) {
        this.settlementMapper = settlementMapper;
        this.diffMapper = diffMapper;
        this.idGenerator = idGenerator;
    }

    /**
     * 保存计算结果。
     *
     * @return 已确认的结算记录（人工修正后保持不变）
     */
    @Transactional
    public EnergySettlementEntity save(long projectId, long meterId, DailySettlement daily) {
        EnergySettlementEntity existing = find(projectId, meterId, daily.statDate());
        OffsetDateTime now = OffsetDateTime.now();
        if (existing == null) {
            EnergySettlementEntity entity = new EnergySettlementEntity();
            entity.id = idGenerator.nextId();
            entity.projectId = projectId;
            entity.meterId = meterId;
            entity.statDate = daily.statDate();
            entity.usage = BigDecimal.valueOf(daily.usage());
            entity.quality = daily.quality().name();
            entity.validRatio = daily.validRatio();
            entity.trace = daily.trace();
            entity.calcVersion = 1;
            entity.adjusted = false;
            entity.createdAt = now;
            entity.updatedAt = now;
            settlementMapper.insert(entity);
            return entity;
        }
        if (Boolean.TRUE.equals(existing.adjusted)) {
            recordDiff(projectId, existing, daily);
            return existing;
        }
        existing.usage = BigDecimal.valueOf(daily.usage());
        existing.quality = daily.quality().name();
        existing.validRatio = daily.validRatio();
        existing.trace = daily.trace();
        existing.calcVersion = (existing.calcVersion == null ? 0 : existing.calcVersion) + 1;
        existing.updatedAt = now;
        settlementMapper.updateById(existing);
        return existing;
    }

    /**
     * 人工修正日结算（只能修正结算，不能修正原始读数）。
     */
    @Transactional
    public EnergySettlementEntity adjust(long projectId, long meterId, LocalDate statDate, BigDecimal usage,
            String reason, long userId) {
        if (usage == null || usage.signum() < 0) {
            throw new BizException(EnergyErrorCode.SETTLEMENT_INVALID, "修正后的用量不能为空且不能为负数");
        }
        if (reason == null || reason.isBlank()) {
            throw new BizException(EnergyErrorCode.SETTLEMENT_INVALID, "必须填写修正原因");
        }
        EnergySettlementEntity entity = find(projectId, meterId, statDate);
        if (entity == null) {
            throw new BizException(EnergyErrorCode.SETTLEMENT_NOT_FOUND, "日结算不存在");
        }
        if (entity.originalUsage == null) {
            entity.originalUsage = entity.usage;
        }
        entity.usage = usage;
        entity.quality = "MANUAL";
        entity.adjusted = true;
        entity.adjustReason = reason;
        entity.adjustedBy = userId;
        entity.adjustedAt = OffsetDateTime.now();
        entity.updatedAt = entity.adjustedAt;
        entity.calcVersion = (entity.calcVersion == null ? 0 : entity.calcVersion) + 1;
        settlementMapper.updateById(entity);
        return entity;
    }

    public EnergySettlementEntity find(long projectId, long meterId, LocalDate statDate) {
        return settlementMapper.selectOne(new QueryWrapper<EnergySettlementEntity>()
                .eq("project_id", projectId).eq("meter_id", meterId).eq("stat_date", statDate));
    }

    /** 按 ID 人工修正（REST 接口使用，需带项目过滤，不暴露资源是否存在）。 */
    @Transactional
    public EnergySettlementEntity adjustById(long projectId, long id, BigDecimal usage, String reason,
            long userId) {
        EnergySettlementEntity entity = settlementMapper.selectOne(
                new QueryWrapper<EnergySettlementEntity>().eq("id", id).eq("project_id", projectId));
        if (entity == null) {
            throw new BizException(EnergyErrorCode.SETTLEMENT_NOT_FOUND, "日结算不存在");
        }
        return adjust(projectId, entity.meterId, entity.statDate, usage, reason, userId);
    }

    /** 分页查询单表日结算（带质量与溯源）。 */
    public EnergyQueryView.SettlementPage page(long projectId, Long meterId, LocalDate from,
            LocalDate to, String quality, int page, int size) {
        QueryWrapper<EnergySettlementEntity> wrapper = new QueryWrapper<EnergySettlementEntity>()
                .eq("project_id", projectId).orderByDesc("stat_date").orderByAsc("meter_id");
        if (meterId != null) {
            wrapper.eq("meter_id", meterId);
        }
        if (from != null) {
            wrapper.ge("stat_date", from);
        }
        if (to != null) {
            wrapper.le("stat_date", to);
        }
        if (quality != null && !quality.isBlank()) {
            wrapper.eq("quality", quality);
        }
        Page<EnergySettlementEntity> result = settlementMapper.selectPage(
                new Page<>(Math.max(page, 1), Math.min(Math.max(size, 1), 200)), wrapper);
        return new EnergyQueryView.SettlementPage(
                result.getRecords().stream().map(EnergySettlementService::toView).toList(),
                result.getTotal(), (int) result.getCurrent(), (int) result.getSize());
    }

    static EnergyQueryView.Settlement toView(EnergySettlementEntity entity) {
        return new EnergyQueryView.Settlement(String.valueOf(entity.id), String.valueOf(entity.meterId),
                entity.statDate, entity.usage, EnergyQuality.valueOf(entity.quality), entity.validRatio,
                entity.trace, entity.calcVersion == null ? 0 : entity.calcVersion,
                Boolean.TRUE.equals(entity.adjusted), entity.adjustReason);
    }

    /** 已被人工修正的结算不覆盖，生成待审核差异记录。 */
    private void recordDiff(long projectId, EnergySettlementEntity existing, DailySettlement daily) {
        EnergySettlementDiffEntity diff = new EnergySettlementDiffEntity();
        diff.id = idGenerator.nextId();
        diff.projectId = projectId;
        diff.meterId = existing.meterId;
        diff.statDate = existing.statDate;
        diff.settlementId = existing.id;
        diff.settledUsage = existing.usage;
        diff.recomputedUsage = BigDecimal.valueOf(daily.usage());
        diff.quality = daily.quality().name();
        diff.trace = daily.trace();
        diff.status = "PENDING_REVIEW";
        diff.createdAt = OffsetDateTime.now();
        diffMapper.insert(diff);
    }
}
