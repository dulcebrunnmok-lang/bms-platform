package com.bms.platform.energy.app;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.bms.platform.energy.domain.CarbonCalculator;
import com.bms.platform.energy.infra.entity.CarbonFactorEntity;
import com.bms.platform.energy.infra.mapper.CarbonFactorMapper;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;

/**
 * 碳排放因子解析（energy-calculation.md 8.2）。
 *
 * <p>查找顺序：项目覆盖 → 全局默认；年份精确 → 最近年份（标记“使用往年因子”）。
 */
@Service
public class CarbonFactorResolver {

    private final CarbonFactorMapper carbonFactorMapper;

    public CarbonFactorResolver(CarbonFactorMapper carbonFactorMapper) {
        this.carbonFactorMapper = carbonFactorMapper;
    }

    public Optional<CarbonCalculator.Factor> resolve(long projectId, String energyType, String gridRegion,
            int year) {
        List<CarbonFactorEntity> candidates = carbonFactorMapper.selectList(
                new QueryWrapper<CarbonFactorEntity>().eq("energy_type", energyType)
                        .le("year", year)
                        .and(w -> w.isNull("project_id").or().eq("project_id", projectId))
                        .orderByDesc("year"));
        CarbonFactorEntity best = null;
        for (CarbonFactorEntity candidate : candidates) {
            if (gridRegion != null && candidate.gridRegion != null
                    && !gridRegion.equals(candidate.gridRegion)) {
                continue;
            }
            if (best == null || (candidate.projectId != null && best.projectId == null)
                    || (candidate.projectId != null && best.projectId != null
                        && candidate.year > best.year)) {
                best = candidate;
            }
        }
        if (best == null) {
            return Optional.empty();
        }
        return Optional.of(new CarbonCalculator.Factor(best.factor, best.year, best.unit,
                best.year < year));
    }
}
