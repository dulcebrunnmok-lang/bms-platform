package com.bms.platform.graphic.app.view;

import java.util.List;
import java.util.Map;

/**
 * 运行态内容与点位绑定解析结果（api-design.md M10：模板画面按 equipId 解析语义键）。
 */
public record GraphicRuntimeView(long graphicId, int publishedVersion, Map<String, Object> content,
        List<ResolvedBinding> bindings) {

    /**
     * 一条已解析的绑定。
     *
     * @param elementId   图元 id
     * @param property    绑定位置
     * @param pointId     解析后的具体点位
     * @param semanticKey 模板画面的语义键；自定义画面为空
     */
    public record ResolvedBinding(String elementId, String property, long pointId,
            String semanticKey) {
    }
}
