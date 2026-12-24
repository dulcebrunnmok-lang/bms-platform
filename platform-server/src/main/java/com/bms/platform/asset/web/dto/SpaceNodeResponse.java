package com.bms.platform.asset.web.dto;

import java.util.List;

/**
 * 空间树节点响应体（对应 contracts/openapi/assets.yaml 的 SpaceNode）。
 */
public class SpaceNodeResponse extends SpaceResponse {

    private List<SpaceNodeResponse> children = List.of();

    public List<SpaceNodeResponse> getChildren() {
        return children;
    }

    public void setChildren(List<SpaceNodeResponse> children) {
        this.children = children == null ? List.of() : children;
    }
}
