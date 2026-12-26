package com.bms.platform.asset.app;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.bms.platform.asset.api.AssetErrorCode;
import com.bms.platform.asset.app.view.PointView;
import com.bms.platform.asset.domain.ChannelProtocol;
import com.bms.platform.asset.domain.ExpressionCycleDetector;
import com.bms.platform.asset.domain.PointExpression;
import com.bms.platform.asset.domain.PointSourceType;
import com.bms.platform.asset.infra.entity.ChannelEntity;
import com.bms.platform.asset.infra.entity.EquipmentEntity;
import com.bms.platform.asset.infra.entity.PointEntity;
import com.bms.platform.asset.infra.entity.UnitDefEntity;
import com.bms.platform.asset.infra.mapper.PointMapper;
import com.bms.platform.asset.infra.mapper.UnitDefMapper;
import com.bms.platform.shared.error.BizException;
import com.bms.platform.shared.id.SnowflakeIdGenerator;
import com.bms.platform.shared.json.JsonSchemaValidator;
import com.bms.platform.shared.web.PageParams;
import com.bms.platform.shared.web.PageResult;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 点位（domain-model 7.1）：增删改查、过滤、语义计算与计算点校验。
 *
 * <p>覆盖的领域不变量：
 * <ul>
 *   <li>1：value_type 创建后不可修改；</li>
 *   <li>2：FIELD 必须有通信设备与地址，VIRTUAL 必须有表达式且不允许循环引用；</li>
 *   <li>8：设备/空间/表达式引用必须属于同一个项目；</li>
 *   <li>10：删除只做软删除；</li>
 *   <li>11：标签变更时在同一事务中重算 semantic_key 与 brick_class。</li>
 * </ul>
 */
@Service
public class PointService {

    private static final String ENTITY_KIND_POINT = "POINT";

    private static final String DEFAULT_WRITE_POLICY_LEVEL = "L3";

    private final PointMapper pointMapper;

    private final SpaceService spaceService;

    private final EquipmentService equipmentService;

    private final TagSemanticService tagSemanticService;

    private final FieldDeviceService fieldDeviceService;

    private final TopologyConfigVersionService configVersionService;

    private final UnitDefMapper unitDefMapper;

    private final JsonSchemaValidator schemaValidator;

    private final ObjectMapper objectMapper;

    private final AssetAccessGuard accessGuard;

    private final SnowflakeIdGenerator idGenerator;

    public PointService(PointMapper pointMapper, SpaceService spaceService, EquipmentService equipmentService,
            TagSemanticService tagSemanticService, FieldDeviceService fieldDeviceService,
            TopologyConfigVersionService configVersionService, UnitDefMapper unitDefMapper,
            JsonSchemaValidator schemaValidator, ObjectMapper objectMapper, AssetAccessGuard accessGuard,
            SnowflakeIdGenerator idGenerator) {
        this.pointMapper = pointMapper;
        this.spaceService = spaceService;
        this.equipmentService = equipmentService;
        this.tagSemanticService = tagSemanticService;
        this.fieldDeviceService = fieldDeviceService;
        this.configVersionService = configVersionService;
        this.unitDefMapper = unitDefMapper;
        this.schemaValidator = schemaValidator;
        this.objectMapper = objectMapper;
        this.accessGuard = accessGuard;
        this.idGenerator = idGenerator;
    }

    /** GET /points：支持语义、空间、网关、可写状态过滤，以及编码/名称全量检索。 */
    public PageResult<PointView> list(long projectId, PageParams params, String markersCsv, String semanticKey,
            String equipType, Long spaceId, Long gatewayId, Boolean writable, String keyword) {
        LambdaQueryWrapper<PointEntity> wrapper = Wrappers.lambdaQuery(PointEntity.class)
                .eq(PointEntity::getProjectId, projectId);
        if (gatewayId != null) {
            List<Long> deviceIds = fieldDeviceService.idsByGateway(projectId, gatewayId);
            if (deviceIds.isEmpty()) {
                return PageResult.empty(params);
            }
            wrapper.in(PointEntity::getFieldDeviceId, deviceIds);
        }
        if (spaceId != null) {
            wrapper.in(PointEntity::getSpaceId, spaceService.subtreeIds(projectId, spaceId));
        } else if (!accessGuard.hasWholeProject(projectId)) {
            List<Long> visibleSpaceIds = spaceService.visibleSpaceIds(projectId);
            if (visibleSpaceIds.isEmpty()) {
                return PageResult.empty(params);
            }
            wrapper.in(PointEntity::getSpaceId, visibleSpaceIds);
        }
        if (equipType != null && !equipType.isBlank()) {
            List<Long> equipmentIds = equipmentService.idsByType(projectId, equipType);
            if (equipmentIds.isEmpty()) {
                return PageResult.empty(params);
            }
            wrapper.in(PointEntity::getEquipId, equipmentIds);
        }
        if (semanticKey != null && !semanticKey.isBlank()) {
            wrapper.eq(PointEntity::getSemanticKey, semanticKey);
        }
        if (writable != null) {
            wrapper.eq(PointEntity::getWritable, writable);
        }
        if (keyword != null && !keyword.isBlank()) {
            String pattern = keyword.trim();
            wrapper.and(query -> query.like(PointEntity::getCode, pattern)
                    .or().like(PointEntity::getName, pattern));
        }
        applyMarkersFilter(wrapper, markersCsv);
        wrapper.orderByAsc(PointEntity::getCode);
        IPage<PointEntity> page = pointMapper.selectPage(new Page<>(params.page(), params.size()), wrapper);
        List<PointView> items = page.getRecords().stream().map(PointService::toView).toList();
        return new PageResult<>(items, page.getTotal(), params.page(), params.size());
    }

    /** GET /points:export：导出当前用户可见、满足过滤条件的全部点位（不分页）。 */
    public List<PointView> exportPoints(long projectId, Long gatewayId, Long spaceId) {
        LambdaQueryWrapper<PointEntity> wrapper = Wrappers.lambdaQuery(PointEntity.class)
                .eq(PointEntity::getProjectId, projectId);
        if (gatewayId != null) {
            List<Long> deviceIds = fieldDeviceService.idsByGateway(projectId, gatewayId);
            if (deviceIds.isEmpty()) {
                return List.of();
            }
            wrapper.in(PointEntity::getFieldDeviceId, deviceIds);
        }
        if (spaceId != null) {
            wrapper.in(PointEntity::getSpaceId, spaceService.subtreeIds(projectId, spaceId));
        } else if (!accessGuard.hasWholeProject(projectId)) {
            List<Long> visibleSpaceIds = spaceService.visibleSpaceIds(projectId);
            if (visibleSpaceIds.isEmpty()) {
                return List.of();
            }
            wrapper.in(PointEntity::getSpaceId, visibleSpaceIds);
        }
        wrapper.orderByAsc(PointEntity::getCode);
        return pointMapper.selectList(wrapper).stream().map(PointService::toView).toList();
    }

    /** GET /points/{id}。 */
    public PointView get(long projectId, long id) {
        return toView(requireVisiblePoint(projectId, id));
    }

    /** POST /points。 */
    @Transactional
    public PointView create(long projectId, PointCommand command) {
        PointEntity entity = insertPoint(projectId, command);
        bumpConfigVersion(projectId, null, entity.getFieldDeviceId());
        return toView(entity);
    }

    /**
     * 批量创建点位（设备自动发现采纳）：全部插入完成后，对涉及的网关各递增一次配置版本，
     * 避免 N 个点位产生 N 条配置变更通知。
     */
    @Transactional
    public List<PointView> createBatch(long projectId, List<PointCommand> commands) {
        List<PointEntity> entities = commands.stream().map(command -> insertPoint(projectId, command)).toList();
        Set<Long> gatewayIds = entities.stream()
                .map(PointEntity::getFieldDeviceId)
                .filter(java.util.Objects::nonNull)
                .map(deviceId -> fieldDeviceService.gatewayIdOf(projectId, deviceId))
                .collect(java.util.stream.Collectors.toSet());
        gatewayIds.forEach(gatewayId -> configVersionService.bump(projectId, gatewayId));
        return entities.stream().map(PointService::toView).toList();
    }

    private PointEntity insertPoint(long projectId, PointCommand command) {
        long id = idGenerator.nextId();
        validatePayload(projectId, id, command, null);
        assertCodeAvailable(projectId, command.code(), null);
        Location location = resolveLocation(projectId, command.equipId(), command.spaceId());

        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        Long actorId = accessGuard.currentUserId();
        PointEntity entity = new PointEntity();
        entity.setId(id);
        entity.setProjectId(projectId);
        entity.setCode(command.code());
        entity.setName(command.name());
        entity.setEquipId(command.equipId());
        entity.setSpaceId(location.spaceId());
        entity.setSourceType(command.sourceType());
        entity.setValueType(command.valueType());
        entity.setFieldDeviceId(command.fieldDeviceId());
        entity.setAddress(command.address());
        entity.setExpression(blankToNull(command.expression()));
        entity.setTransform(command.transform());
        entity.setUnit(command.unit());
        entity.setPrecision(command.precision());
        entity.setValidMin(command.validMin());
        entity.setValidMax(command.validMax());
        entity.setEnumMap(command.enumMap());
        entity.setAcquireMode(command.acquireMode());
        entity.setPollS(command.pollS());
        entity.setStoreDeadband(command.storeDeadband());
        entity.setHeartbeatS(command.heartbeatS());
        boolean writable = Boolean.TRUE.equals(command.writable());
        entity.setWritable(writable);
        entity.setWritePolicy(resolveWritePolicy(writable, command.writePolicy()));
        entity.setMarkers(toArray(command.markers()));
        entity.setTagValues(command.tagValues());
        recomputeSemantics(projectId, entity, location.equipment());
        entity.setEnabled(command.enabled() == null || command.enabled());
        entity.setCreatedAt(now);
        entity.setUpdatedAt(now);
        entity.setCreatedBy(actorId);
        entity.setUpdatedBy(actorId);
        entity.setVersion(0);
        entity.setDeleted(false);
        pointMapper.insert(entity);
        return entity;
    }

    /** PUT /points/{id}：value_type 不可修改（不变量 1）。 */
    @Transactional
    public PointView update(long projectId, long id, PointCommand command) {
        PointEntity entity = requireVisiblePoint(projectId, id);
        Long previousFieldDeviceId = entity.getFieldDeviceId();
        if (command.version() == null || !command.version().equals(entity.getVersion())) {
            throw new BizException(AssetErrorCode.VERSION_CONFLICT, "点位已被他人修改，请刷新后重试");
        }
        validatePayload(projectId, id, command, entity);
        if (!entity.getCode().equals(command.code())) {
            assertCodeAvailable(projectId, command.code(), id);
        }
        Location location = resolveLocation(projectId, command.equipId(), command.spaceId());

        entity.setCode(command.code());
        entity.setName(command.name());
        entity.setEquipId(command.equipId());
        entity.setSpaceId(location.spaceId());
        entity.setSourceType(command.sourceType());
        entity.setFieldDeviceId(command.fieldDeviceId());
        entity.setAddress(command.address());
        entity.setExpression(blankToNull(command.expression()));
        entity.setTransform(command.transform());
        entity.setUnit(command.unit());
        entity.setPrecision(command.precision());
        entity.setValidMin(command.validMin());
        entity.setValidMax(command.validMax());
        entity.setEnumMap(command.enumMap());
        entity.setAcquireMode(command.acquireMode());
        entity.setPollS(command.pollS());
        entity.setStoreDeadband(command.storeDeadband());
        entity.setHeartbeatS(command.heartbeatS());
        boolean writable = Boolean.TRUE.equals(command.writable());
        entity.setWritable(writable);
        entity.setWritePolicy(resolveWritePolicy(writable, command.writePolicy()));
        if (command.markers() != null) {
            entity.setMarkers(toArray(command.markers()));
        }
        if (command.tagValues() != null) {
            entity.setTagValues(command.tagValues());
        }
        recomputeSemantics(projectId, entity, location.equipment());
        if (command.enabled() != null) {
            entity.setEnabled(command.enabled());
        }
        entity.setUpdatedAt(OffsetDateTime.now(ZoneOffset.UTC));
        entity.setUpdatedBy(accessGuard.currentUserId());
        entity.setVersion(entity.getVersion() + 1);
        pointMapper.updateById(entity);
        bumpConfigVersion(projectId, previousFieldDeviceId, entity.getFieldDeviceId());
        return toView(entity);
    }

    /** PUT /points/{id}/tags：同一事务中重算 semantic_key 与 brick_class（不变量 11）。 */
    @Transactional
    public PointView updateTags(long projectId, long id, List<String> markers, Map<String, Object> tagValues) {
        PointEntity entity = requireVisiblePoint(projectId, id);
        EquipmentEntity equipment = entity.getEquipId() == null ? null
                : equipmentService.requireVisibleEquipment(projectId, entity.getEquipId());
        entity.setMarkers(toArray(markers));
        if (tagValues != null) {
            entity.setTagValues(tagValues);
        }
        recomputeSemantics(projectId, entity, equipment);
        entity.setUpdatedAt(OffsetDateTime.now(ZoneOffset.UTC));
        entity.setUpdatedBy(accessGuard.currentUserId());
        entity.setVersion(entity.getVersion() + 1);
        pointMapper.updateById(entity);
        bumpConfigVersion(projectId, entity.getFieldDeviceId(), entity.getFieldDeviceId());
        return toView(entity);
    }

    /** DELETE /points/{id}：只做软删除并停用（不变量 10）。 */
    @Transactional
    public void delete(long projectId, long id) {
        PointEntity entity = requireVisiblePoint(projectId, id);
        pointMapper.update(null, Wrappers.lambdaUpdate(PointEntity.class)
                .eq(PointEntity::getId, id)
                .eq(PointEntity::getProjectId, projectId)
                .set(PointEntity::getEnabled, false)
                .set(PointEntity::getUpdatedAt, OffsetDateTime.now(ZoneOffset.UTC))
                .set(PointEntity::getUpdatedBy, accessGuard.currentUserId()));
        pointMapper.deleteById(id);
        bumpConfigVersion(projectId, entity.getFieldDeviceId(), null);
    }

    /** 取点位并校验其空间/设备对当前用户可见；不可见按 404 处理。 */
    public PointEntity requireVisiblePoint(long projectId, long pointId) {
        PointEntity point = pointMapper.selectOne(Wrappers.lambdaQuery(PointEntity.class)
                .eq(PointEntity::getId, pointId)
                .eq(PointEntity::getProjectId, projectId));
        if (point == null) {
            throw new BizException(AssetErrorCode.POINT_NOT_FOUND, "点位不存在或无权访问");
        }
        if (point.getSpaceId() != null) {
            accessGuard.requireSpaceVisible(projectId, point.getSpaceId());
        } else if (point.getEquipId() != null) {
            equipmentService.requireVisibleEquipment(projectId, point.getEquipId());
        } else if (!accessGuard.hasWholeProject(projectId)) {
            throw new BizException(AssetErrorCode.POINT_NOT_FOUND, "点位不存在或无权访问");
        }
        return point;
    }

    /** 当前用户可见的点位 ID（供语义关系按数据权限过滤）。 */
    public List<Long> visiblePointIds(long projectId) {
        LambdaQueryWrapper<PointEntity> wrapper = Wrappers.lambdaQuery(PointEntity.class)
                .eq(PointEntity::getProjectId, projectId)
                .select(PointEntity::getId);
        if (!accessGuard.hasWholeProject(projectId)) {
            List<Long> visibleSpaceIds = spaceService.visibleSpaceIds(projectId);
            if (visibleSpaceIds.isEmpty()) {
                return List.of();
            }
            wrapper.in(PointEntity::getSpaceId, visibleSpaceIds);
        }
        return pointMapper.selectList(wrapper).stream().map(PointEntity::getId).toList();
    }

    private record Location(Long spaceId, EquipmentEntity equipment) {
    }

    private Location resolveLocation(long projectId, Long equipId, Long spaceId) {
        EquipmentEntity equipment = equipId == null ? null : equipmentService.requireVisibleEquipment(projectId, equipId);
        Long resolvedSpaceId = spaceId;
        if (resolvedSpaceId != null) {
            spaceService.requireVisibleSpace(projectId, resolvedSpaceId);
        } else if (equipment != null) {
            // domain-model 7.1：point.space_id 为空时继承设备的空间
            resolvedSpaceId = equipment.getSpaceId();
        } else if (!accessGuard.hasWholeProject(projectId)) {
            throw new BizException(AssetErrorCode.POINT_LOCATION_REQUIRED,
                    "点位必须关联空间或设备，才能按数据权限归属");
        }
        return new Location(resolvedSpaceId, equipment);
    }

    /** 字段与业务规则校验（不变量 1、2、8）。 */
    private void validatePayload(long projectId, long pointId, PointCommand command, PointEntity existing) {
        if (command.sourceType() == null) {
            throw BizException.invalidArgument("sourceType 不能为空");
        }
        if (command.valueType() == null) {
            throw BizException.invalidArgument("valueType 不能为空");
        }
        if (existing != null && existing.getValueType() != command.valueType()) {
            throw new BizException(AssetErrorCode.VALUE_TYPE_IMMUTABLE, "valueType 创建后不可修改");
        }
        PointSourceType sourceType = command.sourceType();
        ChannelEntity channel = null;
        if (sourceType == PointSourceType.FIELD) {
            if (command.fieldDeviceId() == null) {
                throw new BizException(AssetErrorCode.POINT_FIELD_ADDRESS_REQUIRED,
                        "FIELD 类型的点位必须设置 fieldDeviceId");
            }
            if (command.address() == null || command.address().isEmpty()) {
                throw new BizException(AssetErrorCode.POINT_FIELD_ADDRESS_REQUIRED,
                        "FIELD 类型的点位必须设置 address");
            }
            // 不变量 8：通信设备必须属于同一项目；同时用于校验协议地址分支
            channel = fieldDeviceService.channelOf(projectId, command.fieldDeviceId());
        } else if (command.fieldDeviceId() != null) {
            throw BizException.invalidArgument("只有 FIELD 类型的点位可以设置 fieldDeviceId");
        }
        if (sourceType == PointSourceType.VIRTUAL) {
            PointExpression.validateSyntax(command.expression());
            validateExpression(projectId, pointId, command.expression());
        } else if (command.expression() != null && !command.expression().isBlank()) {
            throw new BizException(AssetErrorCode.EXPRESSION_INVALID, "只有计算点（VIRTUAL）可以配置 expression");
        }
        ChannelProtocol protocol = channel == null ? null : channel.getProtocol();
        if (command.address() != null && (protocol == null || protocol.supportsAddressSchema())) {
            validateJson("point.address", command.address());
        }
        if (protocol != null && protocol.pointAddressField() != null
                && !command.address().containsKey(protocol.pointAddressField())) {
            throw new BizException(AssetErrorCode.PROTOCOL_ADDRESS_MISMATCH,
                    "点位地址与通道协议 " + protocol + " 不匹配，缺少 " + protocol.pointAddressField());
        }
        if (command.transform() != null) {
            validateJson("point.transform", command.transform());
        }
        if (command.writePolicy() != null) {
            validateJson("point.write_policy", command.writePolicy());
        }
        if (command.unit() != null && !command.unit().isBlank()) {
            UnitDefEntity unit = unitDefMapper.selectById(command.unit());
            if (unit == null) {
                throw new BizException(AssetErrorCode.UNIT_NOT_FOUND, "单位不存在：" + command.unit());
            }
        }
        if (command.validMin() != null && command.validMax() != null && command.validMin() > command.validMax()) {
            throw BizException.invalidArgument("validMin 不能大于 validMax");
        }
    }

    /** 表达式引用存在性 + 环检测（不变量 2、8）。 */
    private void validateExpression(long projectId, long pointId, String expression) {
        List<Long> references = PointExpression.references(expression);
        if (!references.isEmpty()) {
            Set<Long> found = pointMapper.selectList(Wrappers.lambdaQuery(PointEntity.class)
                            .eq(PointEntity::getProjectId, projectId)
                            .in(PointEntity::getId, references))
                    .stream()
                    .map(PointEntity::getId)
                    .collect(Collectors.toSet());
            for (Long reference : references) {
                if (!found.contains(reference)) {
                    throw new BizException(AssetErrorCode.EXPRESSION_REFERENCE_NOT_FOUND,
                            "表达式引用的点位不存在或不属于当前项目：" + reference);
                }
            }
        }
        boolean cyclic = ExpressionCycleDetector.hasCycle(pointId, id -> {
            if (id == pointId) {
                return expression;
            }
            PointEntity point = pointMapper.selectOne(Wrappers.lambdaQuery(PointEntity.class)
                    .eq(PointEntity::getId, id)
                    .eq(PointEntity::getProjectId, projectId));
            return point != null && point.getSourceType() == PointSourceType.VIRTUAL ? point.getExpression() : null;
        });
        if (cyclic) {
            throw new BizException(AssetErrorCode.EXPRESSION_CYCLE, "计算点之间不允许循环引用");
        }
    }

    /**
     * 点位所属通信设备的网关配置版本 +1（领域不变量 9）；切换通信设备时新旧网关都递增。
     */
    private void bumpConfigVersion(long projectId, Long previousFieldDeviceId, Long currentFieldDeviceId) {
        Long previousGatewayId = previousFieldDeviceId == null ? null
                : fieldDeviceService.gatewayIdOf(projectId, previousFieldDeviceId);
        Long currentGatewayId = currentFieldDeviceId == null ? null
                : fieldDeviceService.gatewayIdOf(projectId, currentFieldDeviceId);
        if (previousGatewayId != null) {
            configVersionService.bump(projectId, previousGatewayId);
        }
        if (currentGatewayId != null && !currentGatewayId.equals(previousGatewayId)) {
            configVersionService.bump(projectId, currentGatewayId);
        }
    }

    private void validateJson(String schemaName, Map<String, Object> document) {
        schemaValidator.validate(schemaName, objectMapper.valueToTree(document));
    }

    /** 首次设为可写时默认 L3（contracts/schemas/point.write_policy.schema.json）。 */
    private static Map<String, Object> resolveWritePolicy(boolean writable, Map<String, Object> writePolicy) {
        if (!writable) {
            return writePolicy;
        }
        return writePolicy == null ? Map.of("level", DEFAULT_WRITE_POLICY_LEVEL) : writePolicy;
    }

    private void recomputeSemantics(long projectId, PointEntity entity, EquipmentEntity equipment) {
        List<String> markers = entity.getMarkers() == null ? List.of() : List.of(entity.getMarkers());
        String equipType = equipment == null ? null : equipment.getEquipType();
        entity.setSemanticKey(tagSemanticService.semanticKey(projectId, markers));
        entity.setBrickClass(tagSemanticService.brickClass(projectId, ENTITY_KIND_POINT, markers, equipType));
    }

    private void assertCodeAvailable(long projectId, String code, Long excludeId) {
        PointEntity existing = pointMapper.selectOne(Wrappers.lambdaQuery(PointEntity.class)
                .eq(PointEntity::getProjectId, projectId)
                .eq(PointEntity::getCode, code));
        if (existing != null && !existing.getId().equals(excludeId)) {
            throw new BizException(AssetErrorCode.POINT_CODE_EXISTS, "点位编码已存在：" + code);
        }
    }

    /**
     * 标签过滤：PostgreSQL 数组包含（GIN 索引，domain-model 3.7）。
     *
     * <p>该 SQL 使用 {@code @>} 运算符，H2 集成测试不覆盖此分支，由真实 PostgreSQL 覆盖。
     */
    private static void applyMarkersFilter(LambdaQueryWrapper<PointEntity> wrapper, String markersCsv) {
        if (markersCsv == null || markersCsv.isBlank()) {
            return;
        }
        List<String> markers = Arrays.stream(markersCsv.split(","))
                .map(String::trim)
                .filter(marker -> !marker.isEmpty())
                .toList();
        if (markers.isEmpty()) {
            return;
        }
        wrapper.apply("markers @> CAST({0} AS varchar[])", "{" + String.join(",", markers) + "}");
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }

    private static String[] toArray(List<String> markers) {
        return markers == null ? null : markers.toArray(String[]::new);
    }

    private static PointView toView(PointEntity entity) {
        List<String> markers = entity.getMarkers() == null ? List.of() : List.of(entity.getMarkers());
        return new PointView(
                entity.getId(),
                entity.getCode(),
                entity.getName(),
                entity.getEquipId(),
                entity.getSpaceId(),
                entity.getSourceType() == null ? null : entity.getSourceType().name(),
                entity.getValueType() == null ? null : entity.getValueType().name(),
                entity.getFieldDeviceId(),
                entity.getAddress(),
                entity.getExpression(),
                entity.getTransform(),
                entity.getUnit(),
                entity.getPrecision(),
                entity.getValidMin(),
                entity.getValidMax(),
                entity.getEnumMap(),
                entity.getAcquireMode() == null ? null : entity.getAcquireMode().name(),
                entity.getPollS(),
                entity.getStoreDeadband(),
                entity.getHeartbeatS(),
                Boolean.TRUE.equals(entity.getWritable()),
                entity.getWritePolicy(),
                markers,
                entity.getTagValues(),
                entity.getSemanticKey(),
                entity.getBrickClass(),
                !Boolean.FALSE.equals(entity.getEnabled()),
                entity.getVersion() == null ? 0 : entity.getVersion());
    }
}
