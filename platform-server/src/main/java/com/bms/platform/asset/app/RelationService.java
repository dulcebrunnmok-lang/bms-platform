package com.bms.platform.asset.app;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.bms.platform.asset.api.AssetErrorCode;
import com.bms.platform.asset.app.view.RelationView;
import com.bms.platform.asset.domain.EntityKind;
import com.bms.platform.asset.infra.entity.EntityRelationEntity;
import com.bms.platform.asset.infra.mapper.EntityRelationMapper;
import com.bms.platform.shared.error.BizException;
import com.bms.platform.shared.id.SnowflakeIdGenerator;
import com.bms.platform.shared.web.PageParams;
import com.bms.platform.shared.web.PageResult;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 语义关系（domain-model 5.2）：只存树结构以外的关系（FEEDS / SERVES / CONTROLS）。
 *
 * <p>关系两端的实体必须属于当前项目（不变量 8）。SPACE / EQUIPMENT / POINT 都按数据权限校验可见性。
 */
@Service
public class RelationService {

    private final EntityRelationMapper relationMapper;

    private final SpaceService spaceService;

    private final EquipmentService equipmentService;

    private final PointService pointService;

    private final AssetAccessGuard accessGuard;

    private final SnowflakeIdGenerator idGenerator;

    public RelationService(EntityRelationMapper relationMapper, SpaceService spaceService,
            EquipmentService equipmentService, PointService pointService, AssetAccessGuard accessGuard,
            SnowflakeIdGenerator idGenerator) {
        this.relationMapper = relationMapper;
        this.spaceService = spaceService;
        this.equipmentService = equipmentService;
        this.pointService = pointService;
        this.accessGuard = accessGuard;
        this.idGenerator = idGenerator;
    }

    /** GET /relations：按源实体过滤，并按数据权限裁剪。 */
    public PageResult<RelationView> list(long projectId, PageParams params, EntityKind srcKind, Long srcId) {
        LambdaQueryWrapper<EntityRelationEntity> wrapper = Wrappers.lambdaQuery(EntityRelationEntity.class)
                .eq(EntityRelationEntity::getProjectId, projectId);
        if (srcKind != null) {
            wrapper.eq(EntityRelationEntity::getSrcKind, srcKind);
        }
        if (srcId != null) {
            wrapper.eq(EntityRelationEntity::getSrcId, srcId);
        }
        if (!accessGuard.hasWholeProject(projectId)) {
            List<Long> spaceIds = spaceService.visibleSpaceIds(projectId);
            List<Long> equipmentIds = equipmentService.visibleEquipmentIds(projectId);
            List<Long> pointIds = pointService.visiblePointIds(projectId);
            if (spaceIds.isEmpty() && equipmentIds.isEmpty() && pointIds.isEmpty()) {
                return PageResult.empty(params);
            }
            wrapper.and(nested -> {
                boolean first = true;
                if (!spaceIds.isEmpty()) {
                    nested.and(space -> space.eq(EntityRelationEntity::getSrcKind, EntityKind.SPACE)
                            .in(EntityRelationEntity::getSrcId, spaceIds));
                    first = false;
                }
                if (!equipmentIds.isEmpty()) {
                    if (!first) {
                        nested.or();
                    }
                    nested.and(equipment -> equipment.eq(EntityRelationEntity::getSrcKind, EntityKind.EQUIPMENT)
                            .in(EntityRelationEntity::getSrcId, equipmentIds));
                    first = false;
                }
                if (!pointIds.isEmpty()) {
                    if (!first) {
                        nested.or();
                    }
                    nested.and(point -> point.eq(EntityRelationEntity::getSrcKind, EntityKind.POINT)
                            .in(EntityRelationEntity::getSrcId, pointIds));
                }
            });
        }
        wrapper.orderByAsc(EntityRelationEntity::getId);
        IPage<EntityRelationEntity> page = relationMapper.selectPage(new Page<>(params.page(), params.size()),
                wrapper);
        List<RelationView> items = page.getRecords().stream().map(RelationService::toView).toList();
        return new PageResult<>(items, page.getTotal(), params.page(), params.size());
    }

    /** POST /relations：两端实体必须存在且属于当前项目。 */
    @Transactional
    public RelationView create(long projectId, RelationCommand command) {
        if (command.srcKind() == command.dstKind() && command.srcId() == command.dstId()) {
            throw new BizException(AssetErrorCode.RELATION_INVALID, "语义关系的源和目标不能是同一个实体");
        }
        requireReference(projectId, command.srcKind(), command.srcId());
        requireReference(projectId, command.dstKind(), command.dstId());
        Long existing = relationMapper.selectCount(Wrappers.lambdaQuery(EntityRelationEntity.class)
                .eq(EntityRelationEntity::getProjectId, projectId)
                .eq(EntityRelationEntity::getSrcKind, command.srcKind())
                .eq(EntityRelationEntity::getSrcId, command.srcId())
                .eq(EntityRelationEntity::getRelType, command.relType())
                .eq(EntityRelationEntity::getDstKind, command.dstKind())
                .eq(EntityRelationEntity::getDstId, command.dstId()));
        if (existing != null && existing > 0) {
            throw new BizException(AssetErrorCode.RELATION_EXISTS, "语义关系已存在");
        }

        EntityRelationEntity entity = new EntityRelationEntity();
        entity.setId(idGenerator.nextId());
        entity.setProjectId(projectId);
        entity.setSrcKind(command.srcKind());
        entity.setSrcId(command.srcId());
        entity.setRelType(command.relType());
        entity.setDstKind(command.dstKind());
        entity.setDstId(command.dstId());
        entity.setCreatedAt(OffsetDateTime.now(ZoneOffset.UTC));
        entity.setCreatedBy(accessGuard.currentUserId());
        relationMapper.insert(entity);
        return toView(entity);
    }

    /** DELETE /relations/{id}。 */
    @Transactional
    public void delete(long projectId, long id) {
        EntityRelationEntity relation = relationMapper.selectOne(Wrappers.lambdaQuery(EntityRelationEntity.class)
                .eq(EntityRelationEntity::getId, id)
                .eq(EntityRelationEntity::getProjectId, projectId));
        if (relation == null) {
            throw new BizException(AssetErrorCode.RELATION_NOT_FOUND, "语义关系不存在或无权访问");
        }
        requireReference(projectId, relation.getSrcKind(), relation.getSrcId());
        relationMapper.deleteById(id);
    }

    /** 校验关系端点：实体必须存在且在当前用户可见范围内。 */
    private void requireReference(long projectId, EntityKind kind, long id) {
        if (kind == EntityKind.SPACE) {
            spaceService.requireVisibleSpace(projectId, id);
            return;
        }
        if (kind == EntityKind.EQUIPMENT) {
            equipmentService.requireVisibleEquipment(projectId, id);
            return;
        }
        if (kind == EntityKind.POINT) {
            pointService.requireVisiblePoint(projectId, id);
        }
    }

    private static RelationView toView(EntityRelationEntity entity) {
        return new RelationView(
                entity.getId(),
                entity.getSrcKind(),
                entity.getSrcId(),
                entity.getRelType(),
                entity.getDstKind(),
                entity.getDstId());
    }
}
