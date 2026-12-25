package com.bms.platform.asset.infra;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.bms.platform.asset.api.ProjectLookup;
import com.bms.platform.asset.infra.entity.ProjectEntity;
import com.bms.platform.asset.infra.mapper.ProjectMapper;
import java.time.ZoneId;
import java.time.zone.ZoneRulesException;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * {@link ProjectLookup} 的 M02 实现。
 */
@Component
public class AssetProjectLookup implements ProjectLookup {

    private static final ZoneId DEFAULT_ZONE = ZoneId.of("Asia/Shanghai");

    private final ProjectMapper projectMapper;

    public AssetProjectLookup(ProjectMapper projectMapper) {
        this.projectMapper = projectMapper;
    }

    @Override
    public ZoneId timezone(long projectId) {
        ProjectEntity project = projectMapper.selectById(projectId);
        if (project == null || project.getTimezone() == null || project.getTimezone().isBlank()) {
            return DEFAULT_ZONE;
        }
        try {
            return ZoneId.of(project.getTimezone());
        } catch (ZoneRulesException ex) {
            return DEFAULT_ZONE;
        }
    }

    @Override
    public List<Long> activeProjectIds() {
        return projectMapper.selectList(Wrappers.<ProjectEntity>lambdaQuery()
                        .eq(ProjectEntity::getStatus, "ACTIVE")
                        .select(ProjectEntity::getId))
                .stream()
                .map(ProjectEntity::getId)
                .toList();
    }
}
