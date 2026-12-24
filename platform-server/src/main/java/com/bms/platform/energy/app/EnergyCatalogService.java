package com.bms.platform.energy.app;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.bms.platform.energy.api.EnergyErrorCode;
import com.bms.platform.energy.app.view.AllocationView;
import com.bms.platform.energy.app.view.CarbonFactorView;
import com.bms.platform.energy.app.view.CategoryView;
import com.bms.platform.energy.app.view.TenantView;
import com.bms.platform.energy.domain.MeterRules;
import com.bms.platform.energy.infra.entity.CarbonFactorEntity;
import com.bms.platform.energy.infra.entity.EnergyCategoryEntity;
import com.bms.platform.energy.infra.entity.MeterAllocationEntity;
import com.bms.platform.energy.infra.entity.MeterEntity;
import com.bms.platform.energy.infra.entity.TenantEntity;
import com.bms.platform.energy.infra.mapper.CarbonFactorMapper;
import com.bms.platform.energy.infra.mapper.EnergyCategoryMapper;
import com.bms.platform.energy.infra.mapper.MeterAllocationMapper;
import com.bms.platform.energy.infra.mapper.MeterMapper;
import com.bms.platform.energy.infra.mapper.TenantMapper;
import com.bms.platform.energy.infra.mapper.TenantSpaceMapper;
import com.bms.platform.iam.api.AuditTrail;
import com.bms.platform.shared.error.BizException;
import com.bms.platform.shared.id.SnowflakeIdGenerator;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 能耗分项、租户、分摊规则与碳排放因子（M08 T40）。
 */
@Service
public class EnergyCatalogService {

    private static final Set<String> TARGET_KINDS = Set.of("SPACE", "TENANT", "CATEGORY");

    private final EnergyCategoryMapper categoryMapper;

    private final TenantMapper tenantMapper;

    private final TenantSpaceMapper tenantSpaceMapper;

    private final MeterMapper meterMapper;

    private final MeterAllocationMapper allocationMapper;

    private final CarbonFactorMapper carbonFactorMapper;

    private final SnowflakeIdGenerator idGenerator;

    private final AuditTrail auditTrail;

    public EnergyCatalogService(EnergyCategoryMapper categoryMapper, TenantMapper tenantMapper,
            TenantSpaceMapper tenantSpaceMapper, MeterMapper meterMapper,
            MeterAllocationMapper allocationMapper, CarbonFactorMapper carbonFactorMapper,
            SnowflakeIdGenerator idGenerator, AuditTrail auditTrail) {
        this.categoryMapper = categoryMapper;
        this.tenantMapper = tenantMapper;
        this.tenantSpaceMapper = tenantSpaceMapper;
        this.meterMapper = meterMapper;
        this.allocationMapper = allocationMapper;
        this.carbonFactorMapper = carbonFactorMapper;
        this.idGenerator = idGenerator;
        this.auditTrail = auditTrail;
    }

    // ---------- 能耗分项 ----------

    public List<CategoryView> categories(long projectId) {
        return categoryMapper.selectList(new QueryWrapper<EnergyCategoryEntity>()
                        .and(wrapper -> wrapper.isNull("project_id").or().eq("project_id", projectId))
                        .orderByAsc("sort_no"))
                .stream().map(EnergyCatalogService::toView).toList();
    }

    @Transactional
    public CategoryView createCategory(long projectId, long userId, EnergyCommands.CategoryCommand command) {
        if (command.code() == null || command.code().isBlank()
                || command.code().length() > 16) {
            throw invalid("分项编码不能为空且不超过 16 字");
        }
        if (command.name() == null || command.name().isBlank()) {
            throw invalid("分项名称不能为空");
        }
        long exists = categoryMapper.selectCount(new QueryWrapper<EnergyCategoryEntity>()
                .eq("project_id", projectId).eq("code", command.code()));
        if (exists > 0) {
            throw new BizException(EnergyErrorCode.CATEGORY_EXISTS, "分项编码已存在");
        }
        EnergyCategoryEntity entity = new EnergyCategoryEntity();
        entity.id = idGenerator.nextId();
        entity.projectId = projectId;
        entity.code = command.code().trim();
        entity.parentCode = command.parentCode();
        entity.name = command.name().trim();
        entity.energyType = command.energyType();
        entity.sortNo = 100;
        categoryMapper.insert(entity);
        auditTrail.record("nrg:category:create", "POST /api/v1/energy-categories",
                Map.of("code", entity.code));
        return toView(entity);
    }

    // ---------- 租户 ----------

    public List<TenantView> tenants(long projectId) {
        return tenantMapper.selectList(new QueryWrapper<TenantEntity>()
                        .eq("project_id", projectId).eq("deleted", false).orderByAsc("code"))
                .stream().map(this::toView).toList();
    }

    @Transactional
    public TenantView createTenant(long projectId, long userId, EnergyCommands.TenantCommand command) {
        if (command.code() == null || command.code().isBlank() || command.name() == null
                || command.name().isBlank()) {
            throw new BizException(EnergyErrorCode.TENANT_INVALID, "租户编码与名称不能为空");
        }
        long exists = tenantMapper.selectCount(new QueryWrapper<TenantEntity>()
                .eq("project_id", projectId).eq("code", command.code()).eq("deleted", false));
        if (exists > 0) {
            throw new BizException(EnergyErrorCode.TENANT_INVALID, "租户编码已存在");
        }
        TenantEntity entity = new TenantEntity();
        entity.id = idGenerator.nextId();
        entity.projectId = projectId;
        entity.code = command.code().trim();
        entity.name = command.name().trim();
        entity.contact = command.contact();
        entity.areaM2 = command.areaM2();
        entity.createdAt = OffsetDateTime.now();
        entity.updatedAt = OffsetDateTime.now();
        entity.deleted = false;
        tenantMapper.insert(entity);
        if (command.spaceIds() != null) {
            for (Long spaceId : command.spaceIds()) {
                if (spaceId != null) {
                    tenantSpaceMapper.insertOne(entity.id, spaceId, projectId);
                }
            }
        }
        auditTrail.record("nrg:tenant:create", "POST /api/v1/tenants", Map.of("tenantId", entity.id));
        return toView(entity);
    }

    // ---------- 分摊规则 ----------

    public List<AllocationView> allocations(long projectId, Long meterId) {
        QueryWrapper<MeterAllocationEntity> wrapper = new QueryWrapper<MeterAllocationEntity>()
                .eq("project_id", projectId).orderByAsc("effective_from");
        if (meterId != null) {
            wrapper.eq("meter_id", meterId);
        }
        return allocationMapper.selectList(wrapper).stream()
                .map(EnergyCatalogService::toView).toList();
    }

    /** 不变量 7：同表同维度同时间段系数总和不超过 1。 */
    @Transactional
    public AllocationView createAllocation(long projectId, long userId,
            EnergyCommands.AllocationCommand command) {
        if (!TARGET_KINDS.contains(command.targetKind())) {
            throw invalidAllocation("targetKind 只能是 SPACE/TENANT/CATEGORY");
        }
        if (command.meterId() == null) {
            throw invalidAllocation("meterId 不能为空");
        }
        if (command.effectiveFrom() == null) {
            throw invalidAllocation("生效开始时间不能为空");
        }
        if (command.targetId() == null || command.targetId().isBlank()) {
            throw invalidAllocation("targetId 不能为空");
        }
        MeterEntity meter = meterMapper.selectOne(new QueryWrapper<MeterEntity>()
                .eq("id", command.meterId()).eq("project_id", projectId).eq("deleted", false));
        if (meter == null) {
            throw new BizException(EnergyErrorCode.METER_NOT_FOUND, "计量表不存在");
        }
        List<MeterAllocationEntity> existing = allocationMapper.selectList(
                new QueryWrapper<MeterAllocationEntity>().eq("project_id", projectId)
                        .eq("meter_id", command.meterId()).eq("target_kind", command.targetKind()));
        MeterRules.Range candidate = new MeterRules.Range(command.effectiveFrom(), command.effectiveTo());
        BigDecimal sum = BigDecimal.ZERO;
        for (MeterAllocationEntity item : existing) {
            MeterRules.Range range = new MeterRules.Range(item.effectiveFrom, item.effectiveTo);
            if (range.overlaps(candidate)) {
                sum = sum.add(item.coefficient);
            }
        }
        try {
            MeterRules.requireAllocationSum(sum, command.coefficient());
        } catch (IllegalArgumentException ex) {
            throw invalidAllocation(ex.getMessage());
        }
        MeterAllocationEntity entity = new MeterAllocationEntity();
        entity.id = idGenerator.nextId();
        entity.projectId = projectId;
        entity.meterId = command.meterId();
        entity.targetKind = command.targetKind();
        entity.targetId = command.targetId();
        entity.coefficient = command.coefficient();
        entity.effectiveFrom = command.effectiveFrom();
        entity.effectiveTo = command.effectiveTo();
        entity.createdAt = OffsetDateTime.now();
        allocationMapper.insert(entity);
        auditTrail.record("nrg:allocation:create", "POST /api/v1/allocations",
                Map.of("meterId", entity.meterId, "targetId", entity.targetId));
        return toView(entity);
    }

    // ---------- 碳排放因子 ----------

    public List<CarbonFactorView> carbonFactors(long projectId, String energyType, Integer year) {
        QueryWrapper<CarbonFactorEntity> wrapper = new QueryWrapper<CarbonFactorEntity>()
                .and(w -> w.isNull("project_id").or().eq("project_id", projectId))
                .orderByDesc("year");
        if (energyType != null && !energyType.isBlank()) {
            wrapper.eq("energy_type", energyType);
        }
        if (year != null) {
            wrapper.eq("year", year);
        }
        return carbonFactorMapper.selectList(wrapper).stream()
                .map(EnergyCatalogService::toView).toList();
    }

    /** 内置数据导入：按 (项目, 能源, 区域, 年份) 覆盖写入。 */
    @Transactional
    public int importCarbonFactors(long projectId, long userId,
            List<EnergyCommands.CarbonFactorCommand> commands) {
        int count = 0;
        for (EnergyCommands.CarbonFactorCommand command : commands) {
            if (command.energyType() == null || command.factor() == null
                    || command.factor().signum() <= 0 || command.year() < 2000) {
                throw invalidCarbon("碳排放因子必须包含能源类型、年份与正数因子");
            }
            CarbonFactorEntity existing = carbonFactorMapper.selectOne(new QueryWrapper<CarbonFactorEntity>()
                    .eq("project_id", projectId).eq("energy_type", command.energyType())
                    .eq("year", command.year())
                    .and(w -> {
                        if (command.gridRegion() == null) {
                            w.isNull("grid_region");
                        } else {
                            w.eq("grid_region", command.gridRegion());
                        }
                    }));
            CarbonFactorEntity entity = existing == null ? new CarbonFactorEntity() : existing;
            if (existing == null) {
                entity.id = idGenerator.nextId();
                entity.projectId = projectId;
                entity.createdAt = OffsetDateTime.now();
            }
            entity.energyType = command.energyType();
            entity.gridRegion = command.gridRegion();
            entity.year = command.year();
            entity.factor = command.factor();
            entity.unit = command.unit() == null ? "tCO2/MWh" : command.unit();
            entity.source = command.source();
            if (existing == null) {
                carbonFactorMapper.insert(entity);
            } else {
                carbonFactorMapper.updateById(entity);
            }
            count++;
        }
        auditTrail.record("nrg:carbon:import", "POST /api/v1/carbon-factors:import",
                Map.of("count", count));
        return count;
    }

    /** 解析因子：项目覆盖优先，其次全局；年份优先精确，缺失时取最新。 */
    public Optional<BigDecimal> resolveFactor(long projectId, String energyType, String gridRegion,
            int year) {
        List<CarbonFactorEntity> candidates = carbonFactorMapper.selectList(
                new QueryWrapper<CarbonFactorEntity>().eq("energy_type", energyType)
                        .le("year", year)
                        .and(w -> w.isNull("project_id").or().eq("project_id", projectId))
                        .orderByDesc("year"));
        CarbonFactorEntity best = null;
        for (CarbonFactorEntity candidate : candidates) {
            if (gridRegion != null && candidate.gridRegion != null
                    && !gridRegion.equals(candidate.gridRegion)) {
                continue;
            }
            if (best == null || (candidate.projectId != null && best.projectId == null)
                    || (candidate.projectId != null && best.projectId != null
                        && candidate.year > best.year)) {
                best = candidate;
            }
        }
        return Optional.ofNullable(best == null ? null : best.factor);
    }

    private TenantView toView(TenantEntity entity) {
        return new TenantView(entity.id, entity.code, entity.name, entity.contact, entity.areaM2,
                tenantSpaceMapper.selectSpaceIds(entity.id));
    }

    private static CategoryView toView(EnergyCategoryEntity entity) {
        return new CategoryView(entity.id, entity.projectId, entity.code, entity.parentCode, entity.name,
                entity.energyType, entity.sortNo == null ? 0 : entity.sortNo);
    }

    private static AllocationView toView(MeterAllocationEntity entity) {
        return new AllocationView(entity.id, entity.meterId, entity.targetKind, entity.targetId,
                entity.coefficient, entity.effectiveFrom, entity.effectiveTo);
    }

    private static CarbonFactorView toView(CarbonFactorEntity entity) {
        return new CarbonFactorView(entity.id, entity.projectId, entity.energyType, entity.gridRegion,
                entity.year, entity.factor, entity.unit, entity.source);
    }

    private static BizException invalid(String message) {
        return new BizException(EnergyErrorCode.CATEGORY_EXISTS, message);
    }

    private static BizException invalidAllocation(String message) {
        return new BizException(EnergyErrorCode.ALLOCATION_INVALID, message);
    }

    private static BizException invalidCarbon(String message) {
        return new BizException(EnergyErrorCode.CARBON_INVALID, message);
    }

    /** 占位：保留给后续分摊计算使用的有序目标列表。 */
    static List<String> targets(List<AllocationView> allocations) {
        List<String> targets = new ArrayList<>();
        for (AllocationView allocation : allocations) {
            targets.add(allocation.targetKind() + ":" + allocation.targetId());
        }
        return targets;
    }
}
