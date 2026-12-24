package com.bms.platform.asset.app.view;

import java.util.List;

/**
 * 空间树节点（对应 contracts/openapi/assets.yaml 的 SpaceNode = Space + children）。
 */
public record SpaceNodeView(SpaceView space, List<SpaceNodeView> children) {

    public SpaceNodeView {
        children = List.copyOf(children);
    }
}
