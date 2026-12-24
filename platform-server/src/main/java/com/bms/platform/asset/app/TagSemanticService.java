package com.bms.platform.asset.app;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.bms.platform.asset.app.view.TagDefView;
import com.bms.platform.asset.domain.BrickRule;
import com.bms.platform.asset.domain.TagGroup;
import com.bms.platform.asset.domain.TagSemantics;
import com.bms.platform.asset.infra.entity.BrickMappingEntity;
import com.bms.platform.asset.infra.entity.TagDefEntity;
import com.bms.platform.asset.infra.mapper.BrickMappingMapper;
import com.bms.platform.asset.infra.mapper.TagDefMapper;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Service;

/**
 * 标签语义（domain-model 3.5、3.7）：计算 semantic_key 与 brick_class。
 *
 * <p>不变量 11：标签变更后必须在同一事务中重算这两个冗余字段，
 * 调用方（PointService / EquipmentService）负责事务边界。
 */
@Service
public class TagSemanticService {

    private final TagDefMapper tagDefMapper;

    private final BrickMappingMapper brickMappingMapper;

    public TagSemanticService(TagDefMapper tagDefMapper, BrickMappingMapper brickMappingMapper) {
        this.tagDefMapper = tagDefMapper;
        this.brickMappingMapper = brickMappingMapper;
    }

    /** 计算 semantic_key：位置 → 介质 → 物理量 → 修饰 → 功能。 */
    public String semanticKey(long projectId, List<String> markers) {
        return TagSemantics.semanticKey(markers, groups(projectId));
    }

    /** 计算 brick_class：按必需标签数量与优先级选出最合适的一条映射。 */
    public String brickClass(long projectId, String entityKind, List<String> markers, String equipType) {
        List<BrickMappingEntity> rows = brickMappingMapper.selectList(
                Wrappers.lambdaQuery(BrickMappingEntity.class).eq(BrickMappingEntity::getEntityKind, entityKind));
        List<BrickRule> rules = rows.stream()
                .map(row -> new BrickRule(row.getRequiredMarkers(), row.getEquipType(), row.getBrickClass(),
                        row.getPriority() == null ? 0 : row.getPriority()))
                .toList();
        Optional<String> brickClass = BrickRule.resolve(rules, markers, equipType);
        return brickClass.orElse(null);
    }

    /** 标签字典（内置 + 本项目自定义），可按 POINT / EQUIP / SPACE 过滤。 */
    public List<TagDefView> tagDefs(long projectId, String appliesTo) {
        List<TagDefEntity> rows = tagDefMapper.selectList(Wrappers.lambdaQuery(TagDefEntity.class)
                .and(wrapper -> wrapper.isNull(TagDefEntity::getProjectId)
                        .or()
                        .eq(TagDefEntity::getProjectId, projectId)));
        return rows.stream()
                .filter(row -> matchesAppliesTo(row, appliesTo))
                .sorted((left, right) -> {
                    int byGroup = TagGroup.fromCode(left.getTagGroup()).order()
                            - TagGroup.fromCode(right.getTagGroup()).order();
                    return byGroup != 0 ? byGroup : left.getName().compareTo(right.getName());
                })
                .map(row -> new TagDefView(row.getName(), row.getKind(), row.getTagGroup(),
                        row.getAppliesTo() == null ? List.of() : List.of(row.getAppliesTo()), row.getLabelZh()))
                .toList();
    }

    /** 标签名 → 分组，用于语义键排序。 */
    public Map<String, TagGroup> groups(long projectId) {
        List<TagDefEntity> rows = tagDefMapper.selectList(Wrappers.lambdaQuery(TagDefEntity.class)
                .and(wrapper -> wrapper.isNull(TagDefEntity::getProjectId)
                        .or()
                        .eq(TagDefEntity::getProjectId, projectId)));
        Map<String, TagGroup> result = new HashMap<>();
        for (TagDefEntity row : rows) {
            result.put(row.getName(), TagGroup.fromCode(row.getTagGroup()));
        }
        return result;
    }

    private static boolean matchesAppliesTo(TagDefEntity row, String appliesTo) {
        if (appliesTo == null || appliesTo.isBlank()) {
            return true;
        }
        return row.getAppliesTo() != null && Arrays.stream(row.getAppliesTo())
                .anyMatch(value -> value.equalsIgnoreCase(appliesTo));
    }
}
