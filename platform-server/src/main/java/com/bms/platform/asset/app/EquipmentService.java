package com.bms.platform.asset.app;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.bms.platform.asset.api.AssetErrorCode;
import com.bms.platform.asset.app.view.EquipmentView;
import com.bms.platform.asset.domain.ParentChain;
import com.bms.platform.asset.infra.entity.EquipmentEntity;
import com.bms.platform.asset.infra.mapper.EquipmentMapper;
import com.bms.platform.shared.error.BizException;
import com.bms.platform.shared.id.SnowflakeIdGenerator;
import com.bms.platform.shared.web.PageParams;
import com.bms.platform.shared.web.PageResult;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 逻辑设备（domain-model 5.1）：增删改查、组成关系环检测、数据权限过滤。
 */
@Service
public class EquipmentService {

    private static final String ENTITY_KIND_EQUIP = "EQUIP";

    private final EquipmentMapper equipmentMapper;

    private final SpaceService spaceService;

    private final TagSemanticService tagSemanticService;

    private final AssetAccessGuard accessGuard;

    private final SnowflakeIdGenerator idGenerator;

    public EquipmentService(EquipmentMapper equipmentMapper, SpaceService spaceService,
            TagSemanticService tagSemanticService, AssetAccessGuard accessGuard,
            SnowflakeIdGenerator idGenerator) {
        this.equipmentMapper = equipmentMapper;
        this.spaceService = spaceService;
        this.tagSemanticService = tagSemanticService;
        this.accessGuard = accessGuard;
        this.idGenerator = idGenerator;
    }

    /** GET /equipments：spaceId 含子树；markers 必须同时具备；keyword 匹配编码或名称。 */
    public PageResult<EquipmentView> list(long projectId, PageParams params, Long spaceId, String equipType,
            String markersCsv, String keyword) {
        LambdaQueryWrapper<EquipmentEntity> wrapper = Wrappers.lambdaQuery(EquipmentEntity.class)
                .eq(EquipmentEntity::getProjectId, projectId);
        if (spaceId != null) {
            wrapper.in(EquipmentEntity::getSpaceId, spaceService.subtreeIds(projectId, spaceId));
        } else if (!accessGuard.hasWholeProject(projectId)) {
            List<Long> visibleSpaceIds = spaceService.visibleSpaceIds(projectId);
            if (visibleSpaceIds.isEmpty()) {
                return PageResult.empty(params);
            }
            wrapper.in(EquipmentEntity::getSpaceId, visibleSpaceIds);
        }
        if (equipType != null && !equipType.isBlank()) {
            wrapper.eq(EquipmentEntity::getEquipType, equipType);
        }
        if (keyword != null && !keyword.isBlank()) {
            String pattern = keyword.trim();
            wrapper.and(query -> query.like(EquipmentEntity::getCode, pattern)
                    .or().like(EquipmentEntity::getName, pattern));
        }
        applyMarkersFilter(wrapper, markersCsv);
        wrapper.orderByAsc(EquipmentEntity::getCode);
        IPage<EquipmentEntity> page = equipmentMapper.selectPage(new Page<>(params.page(), params.size()), wrapper);
        List<EquipmentView> items = page.getRecords().stream().map(EquipmentService::toView).toList();
        return new PageResult<>(items, page.getTotal(), params.page(), params.size());
    }

    /** GET /equipments/{id}。 */
    public EquipmentView get(long projectId, long id) {
        return toView(requireVisibleEquipment(projectId, id));
    }

    /** POST /equipments。 */
    @Transactional
    public EquipmentView create(long projectId, EquipmentCommand command) {
        spaceService.requireVisibleSpace(projectId, command.spaceId());
        if (command.parentId() != null) {
            requireVisibleEquipment(projectId, command.parentId());
        }
        assertCodeAvailable(projectId, command.code(), null);

        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        Long actorId = accessGuard.currentUserId();
        EquipmentEntity entity = new EquipmentEntity();
        entity.setId(idGenerator.nextId());
        entity.setProjectId(projectId);
        entity.setCode(command.code());
        entity.setName(command.name());
        entity.setEquipType(command.equipType());
        entity.setTemplateId(command.templateId());
        entity.setSpaceId(command.spaceId());
        entity.setParentId(command.parentId());
        entity.setVendor(command.vendor());
        entity.setModel(command.model());
        entity.setSerialNo(command.serialNo());
        entity.setRatedPowerKw(command.ratedPowerKw());
        entity.setInstallDate(command.installDate());
        entity.setPlanX(command.planX());
        entity.setPlanY(command.planY());
        entity.setMarkers(toArray(command.markers()));
        entity.setTagValues(command.tagValues());
        entity.setBrickClass(tagSemanticService.brickClass(projectId, ENTITY_KIND_EQUIP, command.markers(),
                command.equipType()));
        entity.setCreatedAt(now);
        entity.setUpdatedAt(now);
        entity.setCreatedBy(actorId);
        entity.setUpdatedBy(actorId);
        entity.setVersion(0);
        entity.setDeleted(false);
        equipmentMapper.insert(entity);
        return toView(entity);
    }

    /** PUT /equipments/{id}：组成关系不允许形成环（不变量 5）。 */
    @Transactional
    public EquipmentView update(long projectId, long id, EquipmentCommand command) {
        EquipmentEntity entity = requireVisibleEquipment(projectId, id);
        if (command.version() == null || !command.version().equals(entity.getVersion())) {
            throw new BizException(AssetErrorCode.VERSION_CONFLICT, "设备已被他人修改，请刷新后重试");
        }
        spaceService.requireVisibleSpace(projectId, command.spaceId());
        assertNoCompositionCycle(projectId, id, command.parentId());
        if (!entity.getCode().equals(command.code())) {
            assertCodeAvailable(projectId, command.code(), id);
        }

        entity.setCode(command.code());
        entity.setName(command.name());
        entity.setEquipType(command.equipType());
        entity.setTemplateId(command.templateId());
        entity.setSpaceId(command.spaceId());
        entity.setParentId(command.parentId());
        entity.setVendor(command.vendor());
        entity.setModel(command.model());
        entity.setSerialNo(command.serialNo());
        entity.setRatedPowerKw(command.ratedPowerKw());
        entity.setInstallDate(command.installDate());
        entity.setPlanX(command.planX());
        entity.setPlanY(command.planY());
        if (command.markers() != null) {
            entity.setMarkers(toArray(command.markers()));
        }
        if (command.tagValues() != null) {
            entity.setTagValues(command.tagValues());
        }
        List<String> markers = entity.getMarkers() == null ? List.of() : List.of(entity.getMarkers());
        entity.setBrickClass(tagSemanticService.brickClass(projectId, ENTITY_KIND_EQUIP, markers,
                command.equipType()));
        entity.setUpdatedAt(OffsetDateTime.now(ZoneOffset.UTC));
        entity.setUpdatedBy(accessGuard.currentUserId());
        entity.setVersion(entity.getVersion() + 1);
        equipmentMapper.updateById(entity);
        return toView(entity);
    }

    /** DELETE /equipments/{id}：有组成设备时不允许删除（422）。 */
    @Transactional
    public void delete(long projectId, long id) {
        requireVisibleEquipment(projectId, id);
        Long children = equipmentMapper.selectCount(Wrappers.lambdaQuery(EquipmentEntity.class)
                .eq(EquipmentEntity::getProjectId, projectId)
                .eq(EquipmentEntity::getParentId, id));
        if (children != null && children > 0) {
            throw new BizException(AssetErrorCode.EQUIPMENT_HAS_CHILDREN, "设备下仍有组成设备，不能删除");
        }
        equipmentMapper.deleteById(id);
    }

    /** 指定设备类型的设备 ID（按数据权限裁剪），供点位 equipType 过滤。 */
    public List<Long> idsByType(long projectId, String equipType) {
        LambdaQueryWrapper<EquipmentEntity> wrapper = Wrappers.lambdaQuery(EquipmentEntity.class)
                .eq(EquipmentEntity::getProjectId, projectId)
                .eq(EquipmentEntity::getEquipType, equipType)
                .select(EquipmentEntity::getId);
        if (!accessGuard.hasWholeProject(projectId)) {
            List<Long> visibleSpaceIds = spaceService.visibleSpaceIds(projectId);
            if (visibleSpaceIds.isEmpty()) {
                return List.of();
            }
            wrapper.in(EquipmentEntity::getSpaceId, visibleSpaceIds);
        }
        return equipmentMapper.selectList(wrapper).stream().map(EquipmentEntity::getId).toList();
    }

    /** 取设备并校验其安装空间对当前用户可见；不可见按 404 处理。 */
    public EquipmentEntity requireVisibleEquipment(long projectId, long equipmentId) {
        EquipmentEntity equipment = equipmentMapper.selectOne(Wrappers.lambdaQuery(EquipmentEntity.class)
                .eq(EquipmentEntity::getId, equipmentId)
                .eq(EquipmentEntity::getProjectId, projectId));
        if (equipment == null) {
            throw new BizException(AssetErrorCode.EQUIPMENT_NOT_FOUND, "设备不存在或无权访问");
        }
        accessGuard.requireSpaceVisible(projectId, equipment.getSpaceId());
        return equipment;
    }

    /** 当前用户可见空空间内的设备 ID（供语义关系按数据权限过滤）。 */
    public List<Long> visibleEquipmentIds(long projectId) {
        List<Long> spaceIds = spaceService.visibleSpaceIds(projectId);
        if (spaceIds.isEmpty()) {
            return List.of();
        }
        return equipmentMapper.selectList(Wrappers.lambdaQuery(EquipmentEntity.class)
                        .eq(EquipmentEntity::getProjectId, projectId)
                        .in(EquipmentEntity::getSpaceId, spaceIds)
                        .select(EquipmentEntity::getId))
                .stream()
                .map(EquipmentEntity::getId)
                .toList();
    }

    /** 组成关系环检测：候选父节点的祖先链不能回到自身。 */
    private void assertNoCompositionCycle(long projectId, long equipmentId, Long parentId) {
        if (parentId == null) {
            return;
        }
        requireVisibleEquipment(projectId, parentId);
        boolean cyclic = ParentChain.reaches(equipmentId, parentId, parent -> {
            EquipmentEntity row = equipmentMapper.selectOne(Wrappers.lambdaQuery(EquipmentEntity.class)
                    .eq(EquipmentEntity::getId, parent)
                    .eq(EquipmentEntity::getProjectId, projectId));
            return row == null ? null : row.getParentId();
        });
        if (cyclic) {
            throw new BizException(AssetErrorCode.EQUIPMENT_PARENT_CYCLE, "设备组成关系不能形成环");
        }
    }

    private void assertCodeAvailable(long projectId, String code, Long excludeId) {
        EquipmentEntity existing = equipmentMapper.selectOne(Wrappers.lambdaQuery(EquipmentEntity.class)
                .eq(EquipmentEntity::getProjectId, projectId)
                .eq(EquipmentEntity::getCode, code));
        if (existing != null && !existing.getId().equals(excludeId)) {
            throw new BizException(AssetErrorCode.EQUIPMENT_CODE_EXISTS, "设备编码已存在：" + code);
        }
    }

    /**
     * 标签过滤：PostgreSQL 数组包含（GIN 索引，domain-model 3.7）。
     *
     * <p>该 SQL 使用 PostgreSQL 的 {@code @>} 运算符，H2 集成测试不覆盖此分支，
     * 由真实 PostgreSQL 的迁移/接口测试覆盖。
     */
    private static void applyMarkersFilter(LambdaQueryWrapper<EquipmentEntity> wrapper, String markersCsv) {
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

    private static String[] toArray(List<String> markers) {
        return markers == null ? null : markers.toArray(String[]::new);
    }

    private static EquipmentView toView(EquipmentEntity entity) {
        List<String> markers = entity.getMarkers() == null ? List.of() : List.of(entity.getMarkers());
        return new EquipmentView(
                entity.getId(),
                entity.getCode(),
                entity.getName(),
                entity.getEquipType(),
                entity.getTemplateId(),
                entity.getSpaceId(),
                entity.getParentId(),
                entity.getVendor(),
                entity.getModel(),
                entity.getSerialNo(),
                entity.getRatedPowerKw(),
                entity.getInstallDate(),
                entity.getPlanX(),
                entity.getPlanY(),
                markers,
                entity.getBrickClass(),
                entity.getVersion() == null ? 0 : entity.getVersion());
    }
}
