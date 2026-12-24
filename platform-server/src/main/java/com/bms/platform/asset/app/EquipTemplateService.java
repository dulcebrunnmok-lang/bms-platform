package com.bms.platform.asset.app;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.bms.platform.asset.api.AssetErrorCode;
import com.bms.platform.asset.app.view.CompletenessView;
import com.bms.platform.asset.app.view.EquipTemplateView;
import com.bms.platform.asset.app.view.EquipmentView;
import com.bms.platform.asset.domain.PointSourceType;
import com.bms.platform.asset.domain.PointSpec;
import com.bms.platform.asset.infra.entity.EquipTemplateEntity;
import com.bms.platform.asset.infra.entity.EquipmentEntity;
import com.bms.platform.asset.infra.entity.PointEntity;
import com.bms.platform.asset.infra.mapper.EquipTemplateMapper;
import com.bms.platform.asset.infra.mapper.PointMapper;
import com.bms.platform.shared.error.BizException;
import com.bms.platform.shared.json.JsonSchemaValidator;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 设备模板（domain-model 3.6）：模板字典、按模板创建设备并生成点位骨架、完整性检查。
 *
 * <p>骨架点位暂为 MANUAL 来源（尚未绑定采集地址），完成调试后由用户改为 FIELD 并补充
 * fieldDeviceId / address，从而始终满足领域不变量 2。
 */
@Service
public class EquipTemplateService {

    private static final String POINT_SPECS_SCHEMA = "equip_template.point_specs";

    private final EquipTemplateMapper templateMapper;

    private final EquipmentService equipmentService;

    private final PointService pointService;

    private final PointMapper pointMapper;

    private final JsonSchemaValidator schemaValidator;

    private final ObjectMapper objectMapper;

    public EquipTemplateService(EquipTemplateMapper templateMapper, EquipmentService equipmentService,
            PointService pointService, PointMapper pointMapper, JsonSchemaValidator schemaValidator,
            ObjectMapper objectMapper) {
        this.templateMapper = templateMapper;
        this.equipmentService = equipmentService;
        this.pointService = pointService;
        this.pointMapper = pointMapper;
        this.schemaValidator = schemaValidator;
        this.objectMapper = objectMapper;
    }

    /** GET /equip-templates：内置 + 本项目自定义模板。 */
    public List<EquipTemplateView> list(long projectId, String equipType) {
        return templateMapper.selectList(Wrappers.lambdaQuery(EquipTemplateEntity.class)
                        .and(wrapper -> wrapper.isNull(EquipTemplateEntity::getProjectId)
                                .or()
                                .eq(EquipTemplateEntity::getProjectId, projectId))
                        .eq(equipType != null && !equipType.isBlank(), EquipTemplateEntity::getEquipType, equipType)
                        .orderByAsc(EquipTemplateEntity::getEquipType)
                        .orderByAsc(EquipTemplateEntity::getName))
                .stream()
                .map(EquipTemplateService::toView)
                .toList();
    }

    /** POST /equipments:from-template：同事务创建设备与点位骨架。 */
    @Transactional
    public EquipmentView createFromTemplate(long projectId, long templateId, String code, String name,
            Long spaceId, Long parentId) {
        EquipTemplateEntity template = requireTemplate(projectId, templateId);
        List<PointSpec> specs = parseSpecs(template);
        List<String> templateMarkers = template.getMarkers() == null
                ? List.of()
                : List.of(template.getMarkers());

        EquipmentView equipment = equipmentService.create(projectId, new EquipmentCommand(
                code, name, template.getEquipType(), template.getId(), spaceId, parentId,
                null, null, null, null, null, null, null, templateMarkers, null, null));

        for (PointSpec spec : specs) {
            pointService.create(projectId, new PointCommand(
                    pointCode(code, equipment.id(), spec.semanticKey()),
                    spec.displayName() == null ? spec.semanticKey() : spec.displayName(),
                    equipment.id(), null, PointSourceType.MANUAL, spec.valueType(),
                    null, null, null, null, spec.unit(), spec.precision(), null, null, spec.enumMap(),
                    null, null, null, null, spec.writable(), null, spec.markers(), null, true, null));
        }
        return equipment;
    }

    /** GET /equipments/{id}/completeness：与模板比对缺失点位。 */
    public CompletenessView completeness(long projectId, long equipmentId) {
        EquipmentEntity equipment = equipmentService.requireVisibleEquipment(projectId, equipmentId);
        if (equipment.getTemplateId() == null) {
            return new CompletenessView(equipmentId, true, List.of());
        }
        EquipTemplateEntity template = requireTemplate(projectId, equipment.getTemplateId());
        List<PointSpec> specs = parseSpecs(template);
        Set<String> existingKeys = pointMapper.selectList(Wrappers.lambdaQuery(PointEntity.class)
                        .eq(PointEntity::getEquipId, equipmentId)
                        .select(PointEntity::getSemanticKey))
                .stream()
                .map(PointEntity::getSemanticKey)
                .filter(key -> key != null)
                .collect(Collectors.toSet());
        List<CompletenessView.MissingPointView> missing = specs.stream()
                .filter(spec -> !existingKeys.contains(spec.semanticKey()))
                .map(spec -> new CompletenessView.MissingPointView(spec.semanticKey(),
                        spec.valueType().name(), spec.required()))
                .toList();
        boolean complete = missing.stream().noneMatch(CompletenessView.MissingPointView::required);
        return new CompletenessView(equipmentId, complete, missing);
    }

    /** 取模板：内置模板或本项目自定义模板。 */
    public EquipTemplateEntity requireTemplate(long projectId, long templateId) {
        EquipTemplateEntity template = templateMapper.selectById(templateId);
        if (template == null || (template.getProjectId() != null && template.getProjectId() != projectId)) {
            throw new BizException(AssetErrorCode.TEMPLATE_NOT_FOUND, "设备模板不存在：" + templateId);
        }
        return template;
    }

    private List<PointSpec> parseSpecs(EquipTemplateEntity template) {
        List<java.util.Map<String, Object>> raw = template.getPointSpecs();
        if (raw == null || raw.isEmpty()) {
            throw new BizException(AssetErrorCode.TEMPLATE_INVALID, "模板没有配置点位的期望清单");
        }
        schemaValidator.validate(POINT_SPECS_SCHEMA, objectMapper.valueToTree(raw));
        return raw.stream().map(PointSpec::from).toList();
    }

    /** 点位编码：设备编码 + 语义键；超长时退化为语义键 + 设备 ID（仍保证项目内唯一）。 */
    private static String pointCode(String equipmentCode, long equipmentId, String semanticKey) {
        String candidate = equipmentCode + "-" + semanticKey;
        return candidate.length() <= 96 ? candidate : semanticKey + "-" + equipmentId;
    }

    private static EquipTemplateView toView(EquipTemplateEntity entity) {
        return new EquipTemplateView(
                entity.getId(),
                entity.getEquipType(),
                entity.getName(),
                entity.getMarkers() == null ? List.of() : List.of(entity.getMarkers()),
                entity.getPointSpecs() == null ? List.of() : entity.getPointSpecs(),
                entity.getVersion() == null ? 0 : entity.getVersion());
    }
}
