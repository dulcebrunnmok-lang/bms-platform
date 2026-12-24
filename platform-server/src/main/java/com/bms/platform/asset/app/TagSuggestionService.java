package com.bms.platform.asset.app;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.bms.platform.asset.app.view.TagSuggestionView;
import com.bms.platform.asset.infra.entity.PointEntity;
import com.bms.platform.asset.infra.entity.TagNameRuleEntity;
import com.bms.platform.asset.infra.mapper.TagNameRuleMapper;
import com.bms.platform.shared.error.BizException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * 标签推荐（domain-model 3.6）：按 {@code tag_name_rule} 的正则匹配点位名称（或编码），
 * 返回建议标签，<b>不写入</b>点位，必须人工确认后调用 PUT /points/{id}/tags。
 */
@Service
public class TagSuggestionService {

    private static final Logger log = LoggerFactory.getLogger(TagSuggestionService.class);

    /** 单次推荐的点位上限（contracts/openapi/assets.yaml 的 maxItems: 500）。 */
    private static final int MAX_POINTS = 500;

    private final TagNameRuleMapper ruleMapper;

    private final PointService pointService;

    public TagSuggestionService(TagNameRuleMapper ruleMapper, PointService pointService) {
        this.ruleMapper = ruleMapper;
        this.pointService = pointService;
    }

    public List<TagSuggestionView> suggest(long projectId, List<Long> pointIds) {
        if (pointIds == null || pointIds.isEmpty()) {
            throw BizException.invalidArgument("pointIds 不能为空");
        }
        if (pointIds.size() > MAX_POINTS) {
            throw BizException.invalidArgument("单次最多推荐 " + MAX_POINTS + " 个点位");
        }
        List<Rule> rules = loadRules(projectId);
        List<TagSuggestionView> result = new ArrayList<>(pointIds.size());
        for (Long pointId : pointIds) {
            PointEntity point = pointService.requireVisiblePoint(projectId, pointId);
            result.add(suggest(point, rules));
        }
        return result;
    }

    private List<Rule> loadRules(long projectId) {
        List<TagNameRuleEntity> rows = ruleMapper.selectList(Wrappers.lambdaQuery(TagNameRuleEntity.class)
                .and(wrapper -> wrapper.isNull(TagNameRuleEntity::getProjectId)
                        .or()
                        .eq(TagNameRuleEntity::getProjectId, projectId)));
        List<Rule> rules = new ArrayList<>();
        for (TagNameRuleEntity row : rows) {
            try {
                rules.add(new Rule(Pattern.compile(row.getPattern()),
                        row.getMarkers() == null ? List.of() : List.of(row.getMarkers()),
                        row.getConfidence() == null ? 0.5 : row.getConfidence()));
            } catch (PatternSyntaxException ex) {
                log.warn("标签推荐规则的正则表达式不合法，已忽略 ruleId={} pattern={}", row.getId(), row.getPattern());
            }
        }
        return rules;
    }

    private static TagSuggestionView suggest(PointEntity point, List<Rule> rules) {
        Set<String> markers = new LinkedHashSet<>();
        double confidence = 0;
        String name = point.getName() == null ? "" : point.getName();
        for (Rule rule : rules) {
            if (rule.pattern().matcher(name).find()) {
                markers.addAll(rule.markers());
                confidence = Math.max(confidence, rule.confidence());
            }
        }
        if (markers.isEmpty()) {
            String code = point.getCode() == null ? "" : point.getCode();
            for (Rule rule : rules) {
                if (rule.pattern().matcher(code).find()) {
                    markers.addAll(rule.markers());
                    confidence = Math.max(confidence, rule.confidence());
                }
            }
        }
        return new TagSuggestionView(point.getId(), List.copyOf(markers), confidence);
    }

    private record Rule(Pattern pattern, List<String> markers, double confidence) {
    }
}
