package com.bms.ingest.mqtt;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.networknt.schema.JsonSchema;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SpecVersion;
import com.networknt.schema.ValidationMessage;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 上行消息的 JSON Schema 校验（契约优先，architecture.md D9）。
 *
 * <p>Schema 唯一来源是 {@code contracts/mqtt}，构建时复制到 {@code classpath:mqtt}。
 * {@code data.schema.json} 与 {@code status.schema.json} 通过 {@code $ref: "envelope.schema.json"}
 * 引用信封，这里在加载时把本地引用内联，避免运行期依赖网络或额外的 Schema 注册表。
 */
public final class MqttSchemaValidator {

    /** 消息类型到契约文件名的映射。 */
    private static final Map<String, String> FILES = Map.of(
            "envelope", "envelope.schema.json",
            "data", "data.schema.json",
            "status", "status.schema.json");

    private final ObjectMapper mapper;
    private final Map<String, JsonSchema> schemas = new HashMap<>();

    public MqttSchemaValidator(ObjectMapper mapper, Map<String, String> resources) {
        this.mapper = mapper;
        Map<String, JsonNode> documents = new LinkedHashMap<>();
        resources.forEach((name, json) -> documents.put(fileOf(name), readTree(json)));
        JsonSchemaFactory factory = JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012);
        documents.forEach((file, node) -> schemas.put(file, factory.getSchema(inline(node, documents))));
    }

    /** 从 classpath:mqtt/ 加载全部上行 Schema。 */
    public static MqttSchemaValidator fromClasspath(ObjectMapper mapper) {
        Map<String, String> resources = new LinkedHashMap<>();
        FILES.forEach((name, file) -> resources.put(name, readClasspath("/mqtt/" + file)));
        return new MqttSchemaValidator(mapper, resources);
    }

    /**
     * 校验一条消息。
     *
     * @param type 消息类型（data / status）
     * @return 违规信息；空列表表示通过
     */
    public List<String> validate(String type, JsonNode message) {
        JsonSchema schema = schemas.get(fileOf(type));
        if (schema == null) {
            throw new IllegalArgumentException("没有该消息类型的 Schema：" + type);
        }
        Set<ValidationMessage> messages = schema.validate(message);
        List<String> violations = new ArrayList<>(messages.size());
        for (ValidationMessage message1 : messages) {
            violations.add(message1.getMessage());
        }
        return violations;
    }

    private static String fileOf(String name) {
        String file = FILES.get(name);
        if (file == null) {
            throw new IllegalArgumentException("未知消息类型：" + name);
        }
        return file;
    }

    private JsonNode readTree(String json) {
        try {
            return mapper.readTree(json);
        } catch (IOException ex) {
            throw new UncheckedIOException("Schema 内容不是合法 JSON", ex);
        }
    }

    private static String readClasspath(String path) {
        try (InputStream stream = MqttSchemaValidator.class.getResourceAsStream(path)) {
            if (stream == null) {
                throw new IllegalStateException("classpath 缺少契约文件：" + path);
            }
            return new String(stream.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        } catch (IOException ex) {
            throw new UncheckedIOException("读取契约文件失败：" + path, ex);
        }
    }

    /** 把 {@code $ref} 指向同一目录内文件的引用替换为文件内容（只处理本仓库的契约结构）。 */
    private JsonNode inline(JsonNode node, Map<String, JsonNode> documents) {
        if (node.isObject()) {
            JsonNode ref = node.get("$ref");
            if (ref != null && ref.isTextual()) {
                String fileName = ref.asText();
                int slash = fileName.lastIndexOf('/');
                if (slash >= 0) {
                    fileName = fileName.substring(slash + 1);
                }
                JsonNode target = documents.get(fileName);
                if (target != null) {
                    return inline(target.deepCopy(), documents);
                }
            }
            ObjectNode copy = mapper.createObjectNode();
            node.fields().forEachRemaining(entry -> copy.set(entry.getKey(), inline(entry.getValue(), documents)));
            return copy;
        }
        if (node.isArray()) {
            ArrayNode copy = mapper.createArrayNode();
            node.forEach(item -> copy.add(inline(item, documents)));
            return copy;
        }
        return node;
    }
}
