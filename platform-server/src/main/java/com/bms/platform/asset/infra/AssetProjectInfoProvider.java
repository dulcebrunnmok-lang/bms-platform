package com.bms.platform.asset.infra;

import com.bms.platform.asset.infra.entity.ProjectEntity;
import com.bms.platform.asset.infra.mapper.ProjectMapper;
import com.bms.platform.iam.api.ProjectInfo;
import com.bms.platform.iam.api.ProjectInfoProvider;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * {@link ProjectInfoProvider} 的 M02 实现：/me 返回可访问项目的编码与名称。
 */
@Component
public class AssetProjectInfoProvider implements ProjectInfoProvider {

    private final ProjectMapper projectMapper;

    public AssetProjectInfoProvider(ProjectMapper projectMapper) {
        this.projectMapper = projectMapper;
    }

    @Override
    public Optional<ProjectInfo> find(long projectId) {
        ProjectEntity project = projectMapper.selectById(projectId);
        if (project == null) {
            return Optional.empty();
        }
        return Optional.of(new ProjectInfo(project.getId(), project.getCode(), project.getName()));
    }
}
