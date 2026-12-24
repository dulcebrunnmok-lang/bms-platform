package com.bms.platform.asset.domain;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.LongFunction;

/**
 * 计算点引用环检测（domain-model 第 13 节不变量 2）。
 *
 * <p>沿 {@code ${pointId}} 引用遍历；非计算点没有表达式，视为终点。
 */
public final class ExpressionCycleDetector {

    private static final int MAX_NODES = 10_000;

    private ExpressionCycleDetector() {
    }

    /**
     * 判断从 {@code startId} 出发的引用是否回到自身或形成环。
     *
     * @param startId      待检查的点位
     * @param expressionOf 取点位表达式；非计算点或不存在的点位返回 null
     */
    public static boolean hasCycle(long startId, LongFunction<String> expressionOf) {
        Set<Long> visiting = new HashSet<>();
        Set<Long> visited = new HashSet<>();
        return visit(startId, startId, expressionOf, visiting, visited, 0);
    }

    private static boolean visit(long current, long startId, LongFunction<String> expressionOf,
            Set<Long> visiting, Set<Long> visited, int depth) {
        if (depth > MAX_NODES) {
            return true;
        }
        String expression = expressionOf.apply(current);
        if (expression == null) {
            return false;
        }
        List<Long> references = PointExpression.references(expression);
        for (Long reference : references) {
            if (reference == startId) {
                return true;
            }
            if (visited.contains(reference)) {
                continue;
            }
            if (!visiting.add(reference)) {
                return true;
            }
            if (visit(reference, startId, expressionOf, visiting, visited, depth + 1)) {
                return true;
            }
            visiting.remove(reference);
        }
        visited.add(current);
        return false;
    }
}
