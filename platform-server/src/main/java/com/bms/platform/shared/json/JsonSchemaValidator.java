package com.bms.platform.shared.json;

import com.bms.platform.shared.error.BizException;
import com.bms.platform.shared.error.CommonErrorCode;
import com.bms.platform.shared.error.FieldErrorDetail;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.networknt.schema.JsonSchema;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SpecVersion;
import com.networknt.schema.ValidationMessage;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * JSON Schema 校验工具：用于 JSONB 字段（api-design.md 的 JSONB 契约）与 MQTT 消息校验。
 *
 * <p>Schema 文件按名称加载并缓存，名称对应 {@code contracts/schemas/{name}.json} 之类的文件。
 * 校验失败抛 {@link BizException}（400），errors 中给出字段路径与原因。
 */
public final class JsonSchemaValidator {

    /** Schema 加载器，便于在 classpath、文件目录或测试中灵活提供。 */
    @FunctionalInterface
    public interface SchemaSource {
        JsonNode load(String schemaName);
    }

    private final SchemaSource schemaSource;
    private final JsonSchemaFactory factory =
            JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012);
    private final ConcurrentMap<String, JsonSchema> cache = new ConcurrentHashMap<>();

    public JsonSchemaValidator(SchemaSource schemaSource) {
        this.schemaSource = schemaSource;
    }

    /** 校验通过则正常返回，失败抛 400。 */
    public void validate(String schemaName, JsonNode document) {
        List<FieldErrorDetail> errors = collectErrors(schemaName, document);
        if (!errors.isEmpty()) {
            throw new BizException(CommonErrorCode.VALIDATION_FAILED,
                    "JSON 不符合 Schema：" + schemaName, errors);
        }
    }

    /** 返回全部校验错误；通过时返回空列表。 */
    public List<FieldErrorDetail> collectErrors(String schemaName, JsonNode document) {
        Set<ValidationMessage> messages = schema(schemaName).validate(document);
        return messages.stream()
                .map(message -> new FieldErrorDetail(message.getInstanceLocation().toString(),
                        message.getMessage()))
                .toList();
    }

    private JsonSchema schema(String schemaName) {
        return cache.computeIfAbsent(schemaName, name -> factory.getSchema(schemaSource.load(name)));
    }

    /** 从 classpath 目录加载，如 {@code classpath("schemas/")}；兼容两种文件名。 */
    public static SchemaSource classpath(String prefix) {
        String normalized = prefix.endsWith("/") ? prefix : prefix + "/";
        return name -> {
            for (String candidate : candidates(name)) {
                String resource = normalized + candidate;
                try (InputStream in = JsonSchemaValidator.class.getClassLoader().getResourceAsStream(resource)) {
                    if (in != null) {
                        return new ObjectMapper().readTree(in);
                    }
                } catch (IOException ex) {
                    throw new UncheckedIOException("读取 Schema 失败: " + resource, ex);
                }
            }
            throw new IllegalStateException("找不到 Schema 资源: " + normalized + name);
        };
    }

    /** 从文件目录加载，如仓库内的 {@code contracts/schemas}；兼容 {@code name.json} 与 {@code name.schema.json}。 */
    public static SchemaSource directory(Path directory) {
        return name -> {
            Path file = resolveFile(directory, name);
            try (InputStream in = Files.newInputStream(file)) {
                return new ObjectMapper().readTree(in);
            } catch (IOException ex) {
                throw new UncheckedIOException("读取 Schema 失败: " + file, ex);
            }
        };
    }

    private static Path resolveFile(Path directory, String name) {
        for (String candidate : candidates(name)) {
            Path file = directory.resolve(candidate);
            if (Files.isRegularFile(file)) {
                return file;
            }
        }
        throw new IllegalStateException("找不到 Schema 文件: " + directory.resolve(name).toAbsolutePath());
    }

    /**
     * Schema 文件名候选：contracts/ 下的文件命名为 {@code point.transform.schema.json}，
     * 业务代码传入 {@code point.transform} 即可。
     */
    private static List<String> candidates(String name) {
        if (name.endsWith(".json")) {
            return List.of(name);
        }
        return List.of(name + ".json", name + ".schema.json");
    }

    /** 从 URL 加载（如测试资源）。 */
    public static SchemaSource url(URL url) {
        return name -> {
            try (InputStream in = url.openStream()) {
                return new ObjectMapper().readTree(in);
            } catch (IOException ex) {
                throw new UncheckedIOException("读取 Schema 失败: " + url, ex);
            }
        };
    }
}
