package com.bms.ingest.infra;

import com.bms.ingest.app.SnapshotStore;
import com.bms.ingest.domain.Snapshot;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.StringRedisTemplate;

/**
 * 实时快照的 Redis 实现（domain-model 第 11 节）：键 {@code rt:pt:{pointId}}，String(JSON)，无过期时间。
 *
 * <p>读取使用 MGET 批量（每批不超过 2000 个键），写入使用 pipeline，避免逐点往返。
 */
public class RedisSnapshotStore implements SnapshotStore {

    private static final String PREFIX = "rt:pt:";

    private final StringRedisTemplate redis;
    private final ObjectMapper objectMapper;
    private final int batchSize;

    public RedisSnapshotStore(StringRedisTemplate redis, ObjectMapper objectMapper, int batchSize) {
        this.redis = redis;
        this.objectMapper = objectMapper;
        this.batchSize = batchSize;
    }

    @Override
    public Map<Long, Snapshot> read(List<Long> pointIds) {
        Map<Long, Snapshot> result = new HashMap<>(pointIds.size() * 2);
        for (int offset = 0; offset < pointIds.size(); offset += batchSize) {
            List<Long> chunk = pointIds.subList(offset, Math.min(offset + batchSize, pointIds.size()));
            List<String> keys = chunk.stream().map(id -> PREFIX + id).toList();
            List<String> values = redis.opsForValue().multiGet(keys);
            if (values == null) {
                continue;
            }
            for (int index = 0; index < chunk.size(); index++) {
                String json = values.get(index);
                if (json != null) {
                    result.put(chunk.get(index), parse(chunk.get(index), json));
                }
            }
        }
        return result;
    }

    @Override
    public void write(List<Snapshot> snapshots) {
        if (snapshots.isEmpty()) {
            return;
        }
        redis.executePipelined((RedisCallback<Object>) connection -> {
            for (Snapshot snapshot : snapshots) {
                connection.stringCommands().set(bytes(PREFIX + snapshot.pointId()), bytes(toJson(snapshot)));
            }
            return null;
        });
    }

    @Override
    public List<Snapshot> scan(int limit) {
        List<String> keys = new ArrayList<>(Math.min(limit, 1024));
        try (Cursor<String> cursor = redis.scan(ScanOptions.scanOptions().match(PREFIX + "*").count(1000).build())) {
            while (cursor.hasNext() && keys.size() < limit) {
                keys.add(cursor.next());
            }
        }
        if (keys.isEmpty()) {
            return List.of();
        }
        List<String> values = redis.opsForValue().multiGet(keys);
        if (values == null) {
            return List.of();
        }
        List<Snapshot> snapshots = new ArrayList<>(keys.size());
        for (int index = 0; index < keys.size(); index++) {
            String json = values.get(index);
            if (json != null) {
                snapshots.add(parse(pointIdOf(keys.get(index)), json));
            }
        }
        return snapshots;
    }

    private static long pointIdOf(String key) {
        return Long.parseLong(key.substring(PREFIX.length()));
    }

    private String toJson(Snapshot snapshot) {
        ObjectNode node = objectMapper.createObjectNode();
        node.put("v", snapshot.value());
        node.put("ts", snapshot.tsMillis());
        node.put("q", snapshot.quality());
        node.put("rts", snapshot.rtsMillis());
        return node.toString();
    }

    private Snapshot parse(long pointId, String json) {
        try {
            JsonNode node = objectMapper.readTree(json);
            Double value = node.hasNonNull("v") ? node.get("v").asDouble() : null;
            return new Snapshot(pointId, value, node.path("ts").asLong(), node.path("q").asInt(),
                    node.path("rts").asLong());
        } catch (com.fasterxml.jackson.core.JsonProcessingException ex) {
            throw new IllegalStateException("实时快照不是合法 JSON：pointId=" + pointId, ex);
        }
    }

    private static byte[] bytes(String value) {
        return value.getBytes(StandardCharsets.UTF_8);
    }
}
