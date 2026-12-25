package com.bms.platform.graphic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.bms.platform.graphic.domain.GraphicContent;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * T50：画面内容的结构规则（JSON Schema 之外的图元 id 与绑定位置唯一性）。
 */
class GraphicContentTest {

    @Test
    void shouldParseBindingsWithDefaultProperty() {
        Map<String, Object> content = Map.of("width", 100, "height", 100, "elements", List.of(
                Map.of("id", "e1", "type", "TEXT",
                        "bindings", List.of(Map.of("semanticKey", "run-sensor"))),
                Map.of("id", "e2", "type", "TEXT",
                        "bindings", List.of(Map.of("pointId", "9001", "property", "state")))));

        List<GraphicContent.Binding> bindings = GraphicContent.bindings(content);

        assertThat(bindings).hasSize(2);
        assertThat(bindings.get(0).property()).isEqualTo("value");
        assertThat(bindings.get(0).bySemanticKey()).isTrue();
        assertThat(bindings.get(1).pointId()).isEqualTo(9001L);
        assertThat(bindings.get(1).semanticKey()).isNull();
    }

    @Test
    void shouldRejectDuplicateElementId() {
        Map<String, Object> content = Map.of("width", 100, "height", 100, "elements", List.of(
                Map.of("id", "e1", "type", "TEXT"),
                Map.of("id", "e1", "type", "TEXT")));

        assertThatThrownBy(() -> GraphicContent.bindings(content))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("图元 id 重复");
    }

    @Test
    void shouldRejectDuplicateBindingProperty() {
        Map<String, Object> content = Map.of("width", 100, "height", 100, "elements", List.of(
                Map.of("id", "e1", "type", "TEXT", "bindings", List.of(
                        Map.of("pointId", "9001"),
                        Map.of("pointId", "9002")))));

        assertThatThrownBy(() -> GraphicContent.bindings(content))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("绑定位置重复");
    }

    @Test
    void shouldRejectBindingWithBothTargets() {
        Map<String, Object> content = Map.of("width", 100, "height", 100, "elements", List.of(
                Map.of("id", "e1", "type", "TEXT", "bindings", List.of(
                        Map.of("pointId", "9001", "semanticKey", "run-sensor")))));

        assertThatThrownBy(() -> GraphicContent.bindings(content))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("必须且只能指定");
    }
}
