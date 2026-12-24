package com.bms.platform.asset.domain;

import java.util.HashSet;
import java.util.Set;
import java.util.function.LongFunction;

/**
 * 父子链环检测（domain-model 第 13 节不变量 5：空间树、设备组成关系都不允许形成环）。
 *
 * <p>只依赖“取父节点”的函数，不依赖持久化，便于单测。
 */
public final class ParentChain {

    /** 防御脏数据导致的无界遍历。 */
    public static final int MAX_HOPS = 64;

    private ParentChain() {
    }

    /**
     * 从 {@code id} 当前父节点沿父链向上遍历，判断是否回到自身或形成环。
     *
     * @param id       待检查的实体
     * @param parentOf 取父节点的函数；没有父节点时返回 null
     */
    public static boolean hasCycle(long id, LongFunction<Long> parentOf) {
        return reaches(id, parentOf.apply(id), parentOf);
    }

    /**
     * 从指定的新父节点沿父链向上遍历，判断是否回到 {@code id} 或形成环。
     *
     * <p>更新实体时父节点尚未落库，需要显式传入候选父节点。
     *
     * @param id          待检查的实体
     * @param firstParent 候选父节点（可为 null）
     * @param parentOf    取父节点的函数；没有父节点时返回 null
     */
    public static boolean reaches(long id, Long firstParent, LongFunction<Long> parentOf) {
        if (firstParent == null) {
            return false;
        }
        Set<Long> visited = new HashSet<>();
        Long current = firstParent;
        int hops = 0;
        while (current != null) {
            if (current == id || !visited.add(current)) {
                return true;
            }
            if (++hops > MAX_HOPS) {
                return true;
            }
            current = parentOf.apply(current);
        }
        return false;
    }
}
