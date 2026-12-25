package com.bms.platform.graphic.app;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

/**
 * 内置模板画面目录（M10 T54）。
 *
 * <p>模板内容存放在 classpath:graphic-templates/*.json，按需复制到项目下并直接发布，
 * 因此用模板建好的设备可以立刻打开对应画面（同类设备共用一张模板画面）。
 */
@Component
public class BuiltinGraphicCatalog {

    public record Template(String name, String kind, String equipType, String resource) {
    }

    private static final List<Template> TEMPLATES = List.of(
            new Template("空调箱模板画面", "EQUIP_TEMPLATE", "ahu", "graphic-templates/ahu.json"),
            new Template("新风机模板画面", "EQUIP_TEMPLATE", "doas", "graphic-templates/doas.json"),
            new Template("冷站总图", "CUSTOM", null, "graphic-templates/chiller-plant.json"));

    private final ObjectMapper objectMapper;

    public BuiltinGraphicCatalog(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public List<Template> templates() {
        return TEMPLATES;
    }

    public Map<String, Object> content(Template template) {
        try (InputStream input = new ClassPathResource(template.resource()).getInputStream()) {
            return objectMapper.readValue(input,
                    new TypeReference<LinkedHashMap<String, Object>>() {
                    });
        } catch (IOException ex) {
            throw new IllegalStateException("内置模板画面资源读取失败：" + template.resource(), ex);
        }
    }
}
