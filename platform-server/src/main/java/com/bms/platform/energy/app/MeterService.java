package com.bms.platform.energy.app;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.bms.platform.asset.api.PointLookup;
import com.bms.platform.asset.api.PointRef;
import com.bms.platform.energy.api.EnergyErrorCode;
import com.bms.platform.energy.app.view.MeterView;
import com.bms.platform.energy.app.view.RatioView;
import com.bms.platform.energy.app.view.ReplacementView;
import com.bms.platform.energy.domain.MeterRules;
import com.bms.platform.energy.domain.VirtualMeterFormula;
import com.bms.platform.energy.infra.entity.MeterEntity;
import com.bms.platform.energy.infra.entity.MeterRatioEntity;
import com.bms.platform.energy.infra.entity.MeterReplacementEntity;
import com.bms.platform.energy.infra.mapper.MeterMapper;
import com.bms.platform.energy.infra.mapper.MeterRatioMapper;
import com.bms.platform.energy.infra.mapper.MeterReplacementMapper;
import com.bms.platform.iam.api.AuditTrail;
import com.bms.platform.shared.error.BizException;
import com.bms.platform.shared.id.SnowflakeIdGenerator;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 计量表、倍率历史与换表记录（M08 T40）。
 *
 * <p>所有写入都经过 {@link MeterRules} 的领域不变量校验。
 */
@Service
public class MeterService {

    private static final Set<String> KINDS = Set.of("PHYSICAL", "VIRTUAL");

    private static final Set<String> ENERGY_TYPES =
            Set.of("ELEC", "WATER", "GAS", "COOLING", "HEATING", "STEAM");

    private final MeterMapper meterMapper;

    private final MeterRatioMapper ratioMapper;

    private final MeterReplacementMapper replacementMapper;

    private final PointLookup pointLookup;

    private final SnowflakeIdGenerator idGenerator;

    private final AuditTrail auditTrail;

    public MeterService(MeterMapper meterMapper, MeterRatioMapper ratioMapper,
            MeterReplacementMapper replacementMapper, PointLookup pointLookup,
            SnowflakeIdGenerator idGenerator, AuditTrail auditTrail) {
        this.meterMapper = meterMapper;
        this.ratioMapper = ratioMapper;
        this.replacementMapper = replacementMapper;
        this.pointLookup = pointLookup;
        this.idGenerator = idGenerator;
        this.auditTrail = auditTrail;
    }

    public List<MeterView> list(long projectId, String energyType, Boolean enabled) {
        QueryWrapper<MeterEntity> wrapper = new QueryWrapper<MeterEntity>()
                .eq("project_id", projectId).eq("deleted", false).orderByAsc("code");
        if (energyType != null && !energyType.isBlank()) {
            wrapper.eq("energy_type", energyType);
        }
        if (enabled != null) {
            wrapper.eq("enabled", enabled);
        }
        return meterMapper.selectList(wrapper).stream().map(MeterService::toView).toList();
    }

    public MeterView get(long projectId, long id) {
        return toView(require(projectId, id));
    }

    /** 计量拓扑树（parentId 为空的是根）。 */
    public List<MeterNode> tree(long projectId) {
        List<MeterView> meters = list(projectId, null, null);
        Map<Long, List<MeterView>> children = new LinkedHashMap<>();
        List<MeterView> roots = new ArrayList<>();
        for (MeterView meter : meters) {
            if (meter.parentId() == null) {
                roots.add(meter);
            } else {
                children.computeIfAbsent(meter.parentId(), key -> new ArrayList<>()).add(meter);
            }
        }
        return roots.stream().map(root -> node(root, children)).toList();
    }

    private MeterNode node(MeterView meter, Map<Long, List<MeterView>> children) {
        List<MeterNode> nodes = children.getOrDefault(meter.id(), List.of()).stream()
                .map(child -> node(child, children)).toList();
        return new MeterNode(meter, nodes);
    }

    @Transactional
    public MeterView create(long projectId, long userId, EnergyCommands.MeterCommand command) {
        validate(projectId, command, null);
        MeterEntity entity = new MeterEntity();
        entity.id = idGenerator.nextId();
        entity.projectId = projectId;
        entity.createdBy = userId;
        entity.version = 0;
        entity.deleted = false;
        entity.createdAt = OffsetDateTime.now();
        apply(entity, command);
        meterMapper.insert(entity);
        auditTrail.record("nrg:meter:create", "POST /api/v1/meters",
                Map.of("meterId", entity.id, "code", entity.code));
        return toView(entity);
    }

    @Transactional
    public MeterView update(long projectId, long userId, long id, EnergyCommands.MeterCommand command) {
        MeterEntity entity = require(projectId, id);
        if (command.version() != null && command.version() != entity.version) {
            throw new BizException(EnergyErrorCode.METER_INVALID, "计量表已被他人修改，请刷新后重试");
        }
        validate(projectId, command, entity);
        entity.updatedBy = userId;
        entity.version = entity.version == null ? 1 : entity.version + 1;
        apply(entity, command);
        meterMapper.updateById(entity);
        auditTrail.record("nrg:meter:update", "PUT /api/v1/meters/" + id, Map.of("meterId", id));
        return toView(entity);
    }

    @Transactional
    public void delete(long projectId, long userId, long id) {
        MeterEntity entity = require(projectId, id);
        entity.deleted = true;
        entity.enabled = false;
        entity.updatedBy = userId;
        entity.updatedAt = OffsetDateTime.now();
        meterMapper.updateById(entity);
        auditTrail.record("nrg:meter:delete", "DELETE /api/v1/meters/" + id, Map.of("meterId", id));
    }

    public List<RatioView> ratios(long projectId, long meterId) {
        require(projectId, meterId);
        return ratioMapper.selectList(new QueryWrapper<MeterRatioEntity>()
                        .eq("project_id", projectId).eq("meter_id", meterId)
                        .orderByDesc("effective_from"))
                .stream().map(MeterService::toView).toList();
    }

    /** 不变量 6：倍率只能追加，且生效区间不能与历史记录重叠。 */
    @Transactional
    public RatioView addRatio(long projectId, long userId, long meterId, EnergyCommands.RatioCommand command) {
        require(projectId, meterId);
        if (command.multiplier() == null || command.multiplier().signum() <= 0) {
            throw invalidRatio("倍率必须大于 0");
        }
        List<MeterRatioEntity> existing = ratioMapper.selectList(new QueryWrapper<MeterRatioEntity>()
                .eq("project_id", projectId).eq("meter_id", meterId));
        // 新的倍率从 effectiveFrom 生效时，自动关闭此前的开放区间（倍率历史按时间连续）。
        for (MeterRatioEntity item : existing) {
            if (item.effectiveTo == null && item.effectiveFrom.isBefore(command.effectiveFrom())) {
                item.effectiveTo = command.effectiveFrom();
                ratioMapper.updateById(item);
            }
        }
        try {
            MeterRules.requireNoRatioOverlap(existing.stream()
                            .map(item -> new MeterRules.Range(item.effectiveFrom, item.effectiveTo)).toList(),
                    command.effectiveFrom(), command.effectiveTo());
        } catch (IllegalArgumentException ex) {
            throw invalidRatio(ex.getMessage());
        }
        MeterRatioEntity entity = new MeterRatioEntity();
        entity.id = idGenerator.nextId();
        entity.projectId = projectId;
        entity.meterId = meterId;
        entity.ctRatio = command.ctRatio();
        entity.ptRatio = command.ptRatio();
        entity.multiplier = command.multiplier();
        entity.effectiveFrom = command.effectiveFrom();
        entity.effectiveTo = command.effectiveTo();
        entity.reason = command.reason();
        entity.operatorId = userId;
        entity.createdAt = OffsetDateTime.now();
        ratioMapper.insert(entity);
        auditTrail.record("nrg:meter:ratio", "POST /api/v1/meters/" + meterId + "/ratios",
                Map.of("meterId", meterId, "multiplier", command.multiplier()));
        return toView(entity);
    }

    public List<ReplacementView> replacements(long projectId, long meterId) {
        require(projectId, meterId);
        return replacementMapper.selectList(new QueryWrapper<MeterReplacementEntity>()
                        .eq("project_id", projectId).eq("meter_id", meterId)
                        .orderByDesc("replaced_at"))
                .stream().map(MeterService::toView).toList();
    }

    @Transactional
    public ReplacementView addReplacement(long projectId, long userId, long meterId,
            EnergyCommands.ReplacementCommand command) {
        require(projectId, meterId);
        if (command.replacedAt() == null) {
            throw invalidRatio("换表时间不能为空");
        }
        MeterReplacementEntity entity = new MeterReplacementEntity();
        entity.id = idGenerator.nextId();
        entity.projectId = projectId;
        entity.meterId = meterId;
        entity.replacedAt = command.replacedAt();
        entity.oldFinalReading = command.oldFinalReading();
        entity.newInitialReading = command.newInitialReading();
        entity.operatorId = userId;
        entity.remark = command.remark();
        entity.createdAt = OffsetDateTime.now();
        replacementMapper.insert(entity);
        auditTrail.record("nrg:meter:replace", "POST /api/v1/meters/" + meterId + "/replacements",
                Map.of("meterId", meterId));
        return toView(entity);
    }

    private void validate(long projectId, EnergyCommands.MeterCommand command, MeterEntity current) {
        if (command.code() == null || command.code().isBlank() || command.code().length() > 64) {
            throw invalid("编码不能为空且不超过 64 字");
        }
        if (command.name() == null || command.name().isBlank() || command.name().length() > 128) {
            throw invalid("名称不能为空且不超过 128 字");
        }
        if (!KINDS.contains(command.meterKind())) {
            throw invalid("meterKind 只能是 PHYSICAL 或 VIRTUAL");
        }
        if (!ENERGY_TYPES.contains(command.energyType())) {
            throw invalid("energyType 不合法");
        }
        if (command.unit() == null || command.unit().isBlank()) {
            throw invalid("单位不能为空");
        }
        long sameCode = meterMapper.selectCount(new QueryWrapper<MeterEntity>()
                .eq("project_id", projectId).eq("code", command.code()).eq("deleted", false)
                .ne(current != null, "id", current == null ? -1L : current.id));
        if (sameCode > 0) {
            throw new BizException(EnergyErrorCode.METER_CODE_EXISTS, "计量表编码已存在");
        }
        if ("PHYSICAL".equals(command.meterKind())) {
            if (command.pointId() == null) {
                throw invalid("实体表必须绑定点位");
            }
            List<PointRef> points = pointLookup.findByIds(projectId, List.of(command.pointId()));
            PointRef point = points.stream().filter(item -> item.id() == command.pointId()).findFirst()
                    .orElseThrow(() -> invalid("点位不存在或不属于当前项目"));
            try {
                MeterRules.requireAccumPoint(point.valueType());
            } catch (IllegalArgumentException ex) {
                throw invalid(ex.getMessage());
            }
            long bound = meterMapper.selectCount(new QueryWrapper<MeterEntity>()
                    .eq("point_id", command.pointId()).eq("deleted", false)
                    .ne(current != null, "id", current == null ? -1L : current.id));
            try {
                MeterRules.requirePointNotBound(bound > 0);
            } catch (IllegalArgumentException ex) {
                throw invalid(ex.getMessage());
            }
        } else {
            validateFormula(projectId, command, current);
        }
        if (command.parentId() != null) {
            require(projectId, command.parentId());
            Map<Long, Long> parents = new LinkedHashMap<>();
            for (MeterEntity meter : meterMapper.selectList(new QueryWrapper<MeterEntity>()
                    .eq("project_id", projectId).eq("deleted", false))) {
                parents.put(meter.id, meter.parentId);
            }
            try {
                MeterRules.requireNoCycle(current == null ? -1L : current.id, command.parentId(), parents);
            } catch (IllegalArgumentException ex) {
                throw invalid(ex.getMessage());
            }
        }
    }

    /**
     * 虚拟表公式校验（energy-calculation.md 第 6 节）：语法、引用存在性、循环引用。
     */
    private void validateFormula(long projectId, EnergyCommands.MeterCommand command, MeterEntity current) {
        if (command.formula() == null || command.formula().isBlank()) {
            throw invalid("虚拟表必须提供计算公式");
        }
        try {
            VirtualMeterFormula.parse(command.formula());
        } catch (IllegalArgumentException ex) {
            throw invalid(ex.getMessage());
        }
        List<MeterEntity> meters = meterMapper.selectList(new QueryWrapper<MeterEntity>()
                .eq("project_id", projectId).eq("deleted", false));
        java.util.Set<String> codes = new java.util.HashSet<>();
        Map<String, String> formulas = new LinkedHashMap<>();
        for (MeterEntity meter : meters) {
            codes.add(meter.code);
            if ("VIRTUAL".equals(meter.meterKind) && meter.formula != null && !meter.formula.isBlank()
                    && (current == null || !meter.id.equals(current.id))) {
                formulas.put(meter.code, meter.formula);
            }
        }
        for (String code : VirtualMeterFormula.referencedCodes(command.formula())) {
            if (!codes.contains(code)) {
                throw invalid("公式引用的计量表不存在：" + code);
            }
        }
        try {
            VirtualMeterFormula.requireNoCycle(command.code().trim(), command.formula(), formulas);
        } catch (IllegalArgumentException ex) {
            throw invalid(ex.getMessage());
        }
    }

    private void apply(MeterEntity entity, EnergyCommands.MeterCommand command) {
        entity.code = command.code().trim();
        entity.name = command.name().trim();
        entity.meterKind = command.meterKind();
        entity.pointId = "PHYSICAL".equals(command.meterKind()) ? command.pointId() : null;
        entity.formula = "VIRTUAL".equals(command.meterKind()) ? command.formula() : null;
        entity.energyType = command.energyType();
        entity.unit = command.unit();
        entity.parentId = command.parentId();
        entity.categoryCode = command.categoryCode();
        entity.isBilling = command.billing();
        entity.rolloverValue = command.rolloverValue();
        entity.maxHourlyUsage = command.maxHourlyUsage();
        entity.lossThresholdPct = command.lossThresholdPct() == null
                ? new BigDecimal("5") : command.lossThresholdPct();
        entity.enabled = command.enabled();
        entity.updatedAt = OffsetDateTime.now();
    }

    private MeterEntity require(long projectId, long id) {
        MeterEntity entity = meterMapper.selectOne(new QueryWrapper<MeterEntity>()
                .eq("id", id).eq("project_id", projectId).eq("deleted", false));
        if (entity == null) {
            throw new BizException(EnergyErrorCode.METER_NOT_FOUND, "计量表不存在");
        }
        return entity;
    }

    static MeterView toView(MeterEntity entity) {
        return new MeterView(entity.id, entity.projectId, entity.code, entity.name, entity.meterKind,
                entity.pointId, entity.formula, entity.energyType, entity.unit, entity.parentId,
                entity.categoryCode, Boolean.TRUE.equals(entity.isBilling), entity.rolloverValue,
                entity.maxHourlyUsage, entity.lossThresholdPct, !Boolean.FALSE.equals(entity.enabled),
                entity.version == null ? 0 : entity.version, entity.createdAt, entity.updatedAt);
    }

    static RatioView toView(MeterRatioEntity entity) {
        return new RatioView(entity.id, entity.meterId, entity.ctRatio, entity.ptRatio,
                entity.multiplier, entity.effectiveFrom, entity.effectiveTo, entity.reason,
                entity.operatorId, entity.createdAt);
    }

    static ReplacementView toView(MeterReplacementEntity entity) {
        return new ReplacementView(entity.id, entity.meterId, entity.replacedAt,
                entity.oldFinalReading == null ? 0 : entity.oldFinalReading,
                entity.newInitialReading == null ? 0 : entity.newInitialReading,
                entity.operatorId, entity.remark, entity.createdAt);
    }

    private static BizException invalid(String message) {
        return new BizException(EnergyErrorCode.METER_INVALID, message);
    }

    private static BizException invalidRatio(String message) {
        return new BizException(EnergyErrorCode.RATIO_INVALID, message);
    }

    /**
     * 计量拓扑节点。
     */
    public record MeterNode(MeterView meter, List<MeterNode> children) {
    }
}
