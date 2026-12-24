package com.bms.platform.asset.app;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.bms.platform.asset.api.AssetErrorCode;
import com.bms.platform.asset.api.SpaceVisibilityLookup;
import com.bms.platform.asset.app.view.SpaceNodeView;
import com.bms.platform.asset.app.view.SpaceView;
import com.bms.platform.asset.domain.SpacePath;
import com.bms.platform.asset.domain.SpaceType;
import com.bms.platform.asset.infra.entity.EquipmentEntity;
import com.bms.platform.asset.infra.entity.SpaceEntity;
import com.bms.platform.asset.infra.mapper.EquipmentMapper;
import com.bms.platform.asset.infra.mapper.SpaceMapper;
import com.bms.platform.shared.error.BizException;
import com.bms.platform.shared.id.SnowflakeIdGenerator;
import com.bms.platform.shared.web.PageParams;
import com.bms.platform.shared.web.PageResult;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 空间树（domain-model 4.3）：物化路径、移动子树、数据权限过滤。
 */
@Service
public class SpaceService implements SpaceVisibilityLookup {

    /** 同级节点展示顺序：sort_no 升序（空值最后），再按编码。 */
    private static final Comparator<SpaceEntity> DISPLAY_ORDER = Comparator
            .comparing(SpaceEntity::getSortNo, Comparator.nullsLast(Comparator.naturalOrder()))
            .thenComparing(SpaceEntity::getCode, Comparator.nullsLast(Comparator.naturalOrder()));

    private final SpaceMapper spaceMapper;

    private final EquipmentMapper equipmentMapper;

    private final AssetAccessGuard accessGuard;

    private final SnowflakeIdGenerator idGenerator;

    public SpaceService(SpaceMapper spaceMapper, EquipmentMapper equipmentMapper, AssetAccessGuard accessGuard,
            SnowflakeIdGenerator idGenerator) {
        this.spaceMapper = spaceMapper;
        this.equipmentMapper = equipmentMapper;
        this.accessGuard = accessGuard;
        this.idGenerator = idGenerator;
    }

    /** GET /spaces：按 parentId、type 过滤，并自动按数据权限（空间子树）过滤。 */
    public PageResult<SpaceView> list(long projectId, PageParams params, Long parentId, SpaceType type) {
        LambdaQueryWrapper<SpaceEntity> wrapper = Wrappers.lambdaQuery(SpaceEntity.class)
                .eq(SpaceEntity::getProjectId, projectId);
        if (parentId != null) {
            wrapper.eq(SpaceEntity::getParentId, parentId);
        }
        if (type != null) {
            wrapper.eq(SpaceEntity::getType, type);
        }
        if (!applyDataScope(wrapper, projectId)) {
            return PageResult.empty(params);
        }
        wrapper.orderByAsc(SpaceEntity::getPath);
        IPage<SpaceEntity> page = spaceMapper.selectPage(new Page<>(params.page(), params.size()), wrapper);
        List<SpaceView> items = page.getRecords().stream().map(SpaceService::toView).toList();
        return new PageResult<>(items, page.getTotal(), params.page(), params.size());
    }

    /** GET /spaces/tree：整棵树，或指定空间及其子树。 */
    public List<SpaceNodeView> tree(long projectId, Long spaceId) {
        LambdaQueryWrapper<SpaceEntity> wrapper = Wrappers.lambdaQuery(SpaceEntity.class)
                .eq(SpaceEntity::getProjectId, projectId);
        if (spaceId != null) {
            SpaceEntity root = requireVisibleSpace(projectId, spaceId);
            wrapper.likeRight(SpaceEntity::getPath, root.getPath());
        }
        if (!applyDataScope(wrapper, projectId)) {
            return List.of();
        }
        List<SpaceEntity> rows = spaceMapper.selectList(wrapper.orderByAsc(SpaceEntity::getPath));
        if (rows.isEmpty()) {
            return List.of();
        }
        Set<Long> visibleIds = rows.stream().map(SpaceEntity::getId).collect(Collectors.toSet());
        Map<Long, List<SpaceEntity>> childrenByParent = rows.stream()
                .filter(row -> row.getParentId() != null)
                .collect(Collectors.groupingBy(SpaceEntity::getParentId));
        return rows.stream()
                .filter(row -> row.getParentId() == null || !visibleIds.contains(row.getParentId()))
                .sorted(DISPLAY_ORDER)
                .map(row -> toNode(row, childrenByParent))
                .toList();
    }

    /** GET /spaces/{id}。 */
    public SpaceView get(long projectId, long id) {
        return toView(requireVisibleSpace(projectId, id));
    }

    /** POST /spaces：路径与深度由服务端生成。 */
    @Transactional
    public SpaceView create(long projectId, SpaceCommand command) {
        long id = idGenerator.nextId();
        SpacePath path;
        if (command.parentId() == null) {
            assertCanBeRoot(command.type());
            path = SpacePath.root(id);
        } else {
            SpaceEntity parent = requireVisibleSpace(projectId, command.parentId());
            assertCanContain(parent.getType(), command.type());
            path = SpacePath.childOf(pathOf(parent), id);
        }
        assertCodeAvailable(projectId, command.code(), null);

        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        Long actorId = accessGuard.currentUserId();
        SpaceEntity entity = new SpaceEntity();
        entity.setId(id);
        entity.setProjectId(projectId);
        entity.setParentId(command.parentId());
        entity.setType(command.type());
        entity.setCode(command.code());
        entity.setName(command.name());
        entity.setPath(path.value());
        entity.setDepth(path.depth());
        entity.setSortNo(command.sortNo());
        entity.setAreaM2(command.areaM2());
        entity.setUsageType(command.usageType());
        entity.setFloorNo(command.floorNo());
        entity.setMarkers(toArray(command.markers()));
        entity.setTagValues(command.tagValues());
        entity.setCreatedAt(now);
        entity.setUpdatedAt(now);
        entity.setCreatedBy(actorId);
        entity.setUpdatedBy(actorId);
        entity.setVersion(0);
        entity.setDeleted(false);
        spaceMapper.insert(entity);
        return toView(entity);
    }

    /** PUT /spaces/{id}：不改父节点（移动走 moveSpace），类型变更需满足层级约束。 */
    @Transactional
    public SpaceView update(long projectId, long id, SpaceCommand command) {
        SpaceEntity entity = requireVisibleSpace(projectId, id);
        if (command.version() == null || !command.version().equals(entity.getVersion())) {
            throw new BizException(AssetErrorCode.VERSION_CONFLICT, "空间已被他人修改，请刷新后重试");
        }
        if (!entity.getCode().equals(command.code())) {
            assertCodeAvailable(projectId, command.code(), id);
        }
        if (command.type() != null && command.type() != entity.getType()) {
            assertTypeChangeAllowed(projectId, entity, command.type());
            entity.setType(command.type());
        }
        entity.setCode(command.code());
        entity.setName(command.name());
        entity.setSortNo(command.sortNo());
        entity.setAreaM2(command.areaM2());
        entity.setUsageType(command.usageType());
        entity.setFloorNo(command.floorNo());
        if (command.markers() != null) {
            entity.setMarkers(toArray(command.markers()));
        }
        if (command.tagValues() != null) {
            entity.setTagValues(command.tagValues());
        }
        entity.setUpdatedAt(OffsetDateTime.now(ZoneOffset.UTC));
        entity.setUpdatedBy(accessGuard.currentUserId());
        entity.setVersion(entity.getVersion() + 1);
        spaceMapper.updateById(entity);
        return toView(entity);
    }

    /** POST /spaces/{id}:move：同一事务内重算整棵子树的 path 与 depth。 */
    @Transactional
    public SpaceView move(long projectId, long id, Long newParentId, Integer sortNo) {
        SpaceEntity node = requireVisibleSpace(projectId, id);
        SpacePath current = pathOf(node);
        SpacePath moved;
        if (newParentId == null) {
            assertCanBeRoot(node.getType());
            moved = SpacePath.root(id);
        } else {
            SpaceEntity parent = requireVisibleSpace(projectId, newParentId);
            if (current.isAncestorOrSelfOf(parent.getPath())) {
                throw new BizException(AssetErrorCode.SPACE_MOVE_INTO_SUBTREE, "不能把空间移动到自己或自己的子树下");
            }
            assertCanContain(parent.getType(), node.getType());
            moved = SpacePath.childOf(pathOf(parent), id);
        }

        int depthDelta = moved.depth() - current.depth();
        List<SpaceEntity> subtree = spaceMapper.selectList(Wrappers.lambdaQuery(SpaceEntity.class)
                .eq(SpaceEntity::getProjectId, projectId)
                .likeRight(SpaceEntity::getPath, current.value())
                .orderByAsc(SpaceEntity::getDepth));
        int maxDepth = subtree.stream()
                .mapToInt(row -> row.getDepth() == null ? current.depth() : row.getDepth())
                .max()
                .orElse(current.depth());
        if (maxDepth + depthDelta > SpacePath.MAX_DEPTH) {
            throw new BizException(AssetErrorCode.SPACE_DEPTH_EXCEEDED,
                    "移动后子树深度 " + (maxDepth + depthDelta) + " 超过上限 " + SpacePath.MAX_DEPTH);
        }
        for (SpaceEntity row : subtree) {
            String newPath = current.rewriteDescendant(row.getPath(), moved);
            spaceMapper.updatePath(projectId, row.getId(), newPath, row.getDepth() + depthDelta);
        }

        LambdaUpdateWrapper<SpaceEntity> update = Wrappers.lambdaUpdate(SpaceEntity.class)
                .eq(SpaceEntity::getId, id)
                .eq(SpaceEntity::getProjectId, projectId)
                .set(SpaceEntity::getParentId, newParentId)
                .set(SpaceEntity::getUpdatedAt, OffsetDateTime.now(ZoneOffset.UTC))
                .set(SpaceEntity::getUpdatedBy, accessGuard.currentUserId());
        if (sortNo != null) {
            update.set(SpaceEntity::getSortNo, sortNo);
        }
        spaceMapper.update(null, update);
        return toView(spaceMapper.selectById(id));
    }

    /** DELETE /spaces/{id}：有子空间或设备时不允许删除（422）。 */
    @Transactional
    public void delete(long projectId, long id) {
        requireVisibleSpace(projectId, id);
        Long children = spaceMapper.selectCount(Wrappers.lambdaQuery(SpaceEntity.class)
                .eq(SpaceEntity::getProjectId, projectId)
                .eq(SpaceEntity::getParentId, id));
        if (children != null && children > 0) {
            throw new BizException(AssetErrorCode.SPACE_HAS_CHILDREN, "空间下仍有子空间，不能删除");
        }
        Long equipments = equipmentMapper.selectCount(Wrappers.lambdaQuery(EquipmentEntity.class)
                .eq(EquipmentEntity::getProjectId, projectId)
                .eq(EquipmentEntity::getSpaceId, id));
        if (equipments != null && equipments > 0) {
            throw new BizException(AssetErrorCode.SPACE_HAS_EQUIPMENTS, "空间下仍有设备，不能删除");
        }
        spaceMapper.deleteById(id);
    }

    /** 取空间并校验数据权限；不存在或不可见都返回 404。 */
    public SpaceEntity requireVisibleSpace(long projectId, long spaceId) {
        SpaceEntity space = spaceMapper.selectOne(Wrappers.lambdaQuery(SpaceEntity.class)
                .eq(SpaceEntity::getId, spaceId)
                .eq(SpaceEntity::getProjectId, projectId));
        if (space == null) {
            throw new BizException(AssetErrorCode.SPACE_NOT_FOUND, "空间不存在或无权访问");
        }
        accessGuard.requireSpaceVisible(projectId, spaceId);
        return space;
    }

    /** 空间及其子树 ID（含自身）。 */
    public List<Long> subtreeIds(long projectId, long spaceId) {
        SpaceEntity space = requireVisibleSpace(projectId, spaceId);
        return spaceMapper.selectList(Wrappers.lambdaQuery(SpaceEntity.class)
                        .eq(SpaceEntity::getProjectId, projectId)
                        .likeRight(SpaceEntity::getPath, space.getPath())
                        .select(SpaceEntity::getId))
                .stream()
                .map(SpaceEntity::getId)
                .toList();
    }

    /** 当前用户在该项目可见的空间 ID（按数据权限裁剪）。 */
    @Override
    public List<Long> visibleSpaceIds(long projectId) {
        LambdaQueryWrapper<SpaceEntity> wrapper = Wrappers.lambdaQuery(SpaceEntity.class)
                .eq(SpaceEntity::getProjectId, projectId);
        if (!applyDataScope(wrapper, projectId)) {
            return List.of();
        }
        return spaceMapper.selectList(wrapper.select(SpaceEntity::getId)).stream()
                .map(SpaceEntity::getId)
                .toList();
    }

    /**
     * 追加数据权限条件；返回 false 表示没有任何可见空间。
     *
     * <p>角色限定空间子树时，用物化路径前缀匹配（domain-model 4.3）。
     */
    private boolean applyDataScope(LambdaQueryWrapper<SpaceEntity> wrapper, long projectId) {
        if (accessGuard.hasWholeProject(projectId)) {
            return true;
        }
        List<String> prefixes = visiblePrefixes(projectId);
        if (prefixes.isEmpty()) {
            return false;
        }
        wrapper.and(nested -> {
            for (int i = 0; i < prefixes.size(); i++) {
                if (i > 0) {
                    nested.or();
                }
                nested.likeRight(SpaceEntity::getPath, prefixes.get(i));
            }
        });
        return true;
    }

    private List<String> visiblePrefixes(long projectId) {
        Set<Long> roots = accessGuard.visibleSpaceRoots(projectId);
        if (roots.isEmpty()) {
            return List.of();
        }
        return spaceMapper.selectList(Wrappers.lambdaQuery(SpaceEntity.class)
                        .eq(SpaceEntity::getProjectId, projectId)
                        .in(SpaceEntity::getId, roots))
                .stream()
                .map(SpaceEntity::getPath)
                .toList();
    }

    private SpaceNodeView toNode(SpaceEntity row, Map<Long, List<SpaceEntity>> childrenByParent) {
        List<SpaceNodeView> children = childrenByParent.getOrDefault(row.getId(), List.of()).stream()
                .sorted(DISPLAY_ORDER)
                .map(child -> toNode(child, childrenByParent))
                .toList();
        return new SpaceNodeView(toView(row), children);
    }

    private static SpacePath pathOf(SpaceEntity entity) {
        return new SpacePath(entity.getPath(), entity.getDepth());
    }

    private void assertCanBeRoot(SpaceType type) {
        if (type == null || !type.canBeRoot()) {
            throw new BizException(AssetErrorCode.SPACE_TYPE_NOT_ALLOWED, "根空间必须是园区（SITE）");
        }
    }

    private void assertCanContain(SpaceType parentType, SpaceType childType) {
        if (childType == null || parentType == null || !parentType.canContain(childType)) {
            throw new BizException(AssetErrorCode.SPACE_TYPE_NOT_ALLOWED,
                    "空间层级不允许：" + parentType + " 下不能创建 " + childType);
        }
    }

    private void assertTypeChangeAllowed(long projectId, SpaceEntity entity, SpaceType newType) {
        if (entity.getParentId() == null) {
            assertCanBeRoot(newType);
        } else {
            SpaceEntity parent = requireVisibleSpace(projectId, entity.getParentId());
            assertCanContain(parent.getType(), newType);
        }
        List<SpaceEntity> children = spaceMapper.selectList(Wrappers.lambdaQuery(SpaceEntity.class)
                .eq(SpaceEntity::getProjectId, projectId)
                .eq(SpaceEntity::getParentId, entity.getId())
                .select(SpaceEntity::getId, SpaceEntity::getType, SpaceEntity::getParentId));
        for (SpaceEntity child : children) {
            assertCanContain(newType, child.getType());
        }
    }

    private void assertCodeAvailable(long projectId, String code, Long excludeId) {
        SpaceEntity existing = spaceMapper.selectOne(Wrappers.lambdaQuery(SpaceEntity.class)
                .eq(SpaceEntity::getProjectId, projectId)
                .eq(SpaceEntity::getCode, code));
        if (existing != null && !existing.getId().equals(excludeId)) {
            throw new BizException(AssetErrorCode.SPACE_CODE_EXISTS, "空间编码已存在：" + code);
        }
    }

    private static String[] toArray(List<String> markers) {
        return markers == null ? null : markers.toArray(String[]::new);
    }

    private static SpaceView toView(SpaceEntity entity) {
        List<String> markers = entity.getMarkers() == null ? List.of() : List.of(entity.getMarkers());
        return new SpaceView(
                entity.getId(),
                entity.getParentId(),
                entity.getType() == null ? null : entity.getType().name(),
                entity.getCode(),
                entity.getName(),
                entity.getPath(),
                entity.getDepth() == null ? 0 : entity.getDepth(),
                entity.getSortNo(),
                entity.getAreaM2(),
                entity.getUsageType(),
                entity.getFloorNo(),
                markers,
                entity.getTagValues(),
                entity.getGeometry(),
                entity.getVersion() == null ? 0 : entity.getVersion());
    }
}
