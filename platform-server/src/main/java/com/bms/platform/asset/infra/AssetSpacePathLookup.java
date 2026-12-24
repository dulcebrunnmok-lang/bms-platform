package com.bms.platform.asset.infra;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.bms.platform.asset.infra.entity.SpaceEntity;
import com.bms.platform.asset.infra.mapper.SpaceMapper;
import com.bms.platform.iam.api.SpacePathLookup;
import com.bms.platform.shared.tenant.TenantIgnore;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * {@link SpacePathLookup} 的 M02 实现：供 IAM 计算“空间子树”数据权限。
 *
 * <p>调用方（IAM 的 /me、数据权限判断）可能没有 X-Project-Id 上下文，
 * 因此这里用 {@link TenantIgnore} 豁免多租户插件，并在 SQL 里显式过滤 project_id，
 * 保证不会退化为跨项目查询。
 */
@Component
public class AssetSpacePathLookup implements SpacePathLookup {

    private final SpaceMapper spaceMapper;

    public AssetSpacePathLookup(SpaceMapper spaceMapper) {
        this.spaceMapper = spaceMapper;
    }

    @Override
    public Optional<String> pathOf(long projectId, long spaceId) {
        return TenantIgnore.call(() -> {
            SpaceEntity space = spaceMapper.selectOne(Wrappers.lambdaQuery(SpaceEntity.class)
                    .eq(SpaceEntity::getId, spaceId)
                    .eq(SpaceEntity::getProjectId, projectId));
            return space == null ? Optional.<String>empty() : Optional.of(space.getPath());
        });
    }
}
