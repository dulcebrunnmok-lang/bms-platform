package com.bms.platform.asset.domain;

import com.bms.platform.asset.api.AssetErrorCode;
import com.bms.platform.shared.error.BizException;

/**
 * 空间物化路径（domain-model 4.3）：{@code /101/205/389/}，depth 从 1 开始。
 *
 * <p>子树判断等价于前缀匹配。路径由服务端在创建/移动时生成，客户端不可修改。
 */
public record SpacePath(String value, int depth) {

    /** 一期限制最大深度为 6（domain-model 4.3）。 */
    public static final int MAX_DEPTH = 6;

    public SpacePath {
        if (value == null || value.isBlank() || !value.startsWith("/") || !value.endsWith("/")) {
            throw new IllegalArgumentException("物化路径格式应为 /id/id/");
        }
        if (depth < 1) {
            throw new IllegalArgumentException("空间 depth 从 1 开始");
        }
    }

    /** 根节点路径。 */
    public static SpacePath root(long id) {
        return new SpacePath("/" + id + "/", 1);
    }

    /** 子节点路径；超过深度上限抛 422。 */
    public static SpacePath childOf(SpacePath parent, long id) {
        int childDepth = parent.depth() + 1;
        if (childDepth > MAX_DEPTH) {
            throw new BizException(AssetErrorCode.SPACE_DEPTH_EXCEEDED,
                    "空间最多 " + MAX_DEPTH + " 层，当前已到第 " + parent.depth() + " 层");
        }
        return new SpacePath(parent.value() + id + "/", childDepth);
    }

    /** 自身或后代判断（前缀匹配）。 */
    public boolean isAncestorOrSelfOf(String otherPath) {
        return otherPath != null && otherPath.startsWith(value);
    }

    /**
     * 子树内某个后代在移动后的新路径。
     *
     * @param descendantPath 后代当前路径（必须以本节点路径为前缀）
     * @param moved          本节点移动后的路径
     */
    public String rewriteDescendant(String descendantPath, SpacePath moved) {
        if (!isAncestorOrSelfOf(descendantPath)) {
            throw new IllegalArgumentException("后代路径必须以当前节点路径为前缀");
        }
        return moved.value() + descendantPath.substring(value.length());
    }
}
