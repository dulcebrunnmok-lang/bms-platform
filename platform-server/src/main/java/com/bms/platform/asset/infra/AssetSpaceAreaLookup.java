package com.bms.platform.asset.infra;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.bms.platform.asset.api.SpaceAreaLookup;
import com.bms.platform.asset.infra.entity.SpaceEntity;
import com.bms.platform.asset.infra.mapper.SpaceMapper;
import java.math.BigDecimal;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * {@link SpaceAreaLookup} 的 M02 实现。
 */
@Component
public class AssetSpaceAreaLookup implements SpaceAreaLookup {

    private final SpaceMapper spaceMapper;

    public AssetSpaceAreaLookup(SpaceMapper spaceMapper) {
        this.spaceMapper = spaceMapper;
    }

    @Override
    public BigDecimal areaOf(long projectId, long spaceId) {
        SpaceEntity space = spaceMapper.selectOne(new QueryWrapper<SpaceEntity>()
                .eq("id", spaceId).eq("project_id", projectId));
        return space == null ? null : space.getAreaM2();
    }

    @Override
    public BigDecimal totalArea(long projectId) {
        List<SpaceEntity> spaces = spaceMapper.selectList(new QueryWrapper<SpaceEntity>()
                .select("id", "parent_id", "area_m2").eq("project_id", projectId));
        Set<Long> parents = new HashSet<>();
        for (SpaceEntity space : spaces) {
            if (space.getParentId() != null) {
                parents.add(space.getParentId());
            }
        }
        BigDecimal total = null;
        for (SpaceEntity space : spaces) {
            if (parents.contains(space.getId()) || space.getAreaM2() == null) {
                continue;
            }
            total = total == null ? space.getAreaM2() : total.add(space.getAreaM2());
        }
        return total;
    }
}
