package com.bms.platform.asset.infra;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.bms.platform.asset.api.SpaceSubtreeLookup;
import com.bms.platform.asset.infra.entity.SpaceEntity;
import com.bms.platform.asset.infra.mapper.SpaceMapper;
import com.bms.platform.shared.tenant.TenantIgnore;
import java.util.List;
import org.springframework.stereotype.Service;

/**
 * {@link SpaceSubtreeLookup} 的 M02 实现：物化路径前缀匹配。
 */
@Service
public class AssetSpaceSubtreeLookup implements SpaceSubtreeLookup {

    private final SpaceMapper spaceMapper;

    public AssetSpaceSubtreeLookup(SpaceMapper spaceMapper) {
        this.spaceMapper = spaceMapper;
    }

    @Override
    public List<Long> subtreeIds(long projectId, long spaceId) {
        return TenantIgnore.call(() -> {
            SpaceEntity root = spaceMapper.selectOne(Wrappers.lambdaQuery(SpaceEntity.class)
                    .eq(SpaceEntity::getId, spaceId)
                    .eq(SpaceEntity::getProjectId, projectId));
            if (root == null) {
                return List.of();
            }
            return spaceMapper.selectList(Wrappers.lambdaQuery(SpaceEntity.class)
                            .eq(SpaceEntity::getProjectId, projectId)
                            .likeRight(SpaceEntity::getPath, root.getPath()))
                    .stream().map(SpaceEntity::getId).toList();
        });
    }
}
