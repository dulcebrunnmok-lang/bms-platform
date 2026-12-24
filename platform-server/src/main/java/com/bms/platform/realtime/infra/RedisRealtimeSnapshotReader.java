package com.bms.platform.realtime.infra;

import com.bms.platform.realtime.app.RealtimeSnapshotReader;
import com.bms.platform.realtime.domain.Snapshot;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.data.redis.core.StringRedisTemplate;

/**
 * 实时快照的 Redis 读取实现（domain-model 第 11 节）：键 {@code rt:pt:{pointId}}，String(JSON)。
 *
 * <p>JSON 结构与 M04 的写入保持一致：{@code {"v": 值, "ts": 设备时间, "q": 质量码, "rts": 接收时间}}。
 */
public class RedisRealtimeSnapshotReader implements RealtimeSnapshotReader {

    private static final String PREFIX = "rt:pt:";

    private final StringRedisTemplate redis;

    private final ObjectMapper objectMapper;

    private final int batchSize;

    public RedisRealtimeSnapshotReader(StringRedisTemplate redis, ObjectMapper objectMapper, int batchSize) {
        this.redis = redis;
        this.objectMapper = objectMapper;
        this.batchSize = Math.max(1, batchSize);
    }

    @Override
    public Map<Long, Snapshot> read(Collection<Long> pointIds) {
        List<Long> ids = List.copyOf(pointIds);
        Map<Long, Snapshot> snapshots = new HashMap<>(ids.size() * 2);
        for (int offset = 0; offset < ids.size(); offset += batchSize) {
            List<Long> chunk = ids.subList(offset, Math.min(offset + batchSize, ids.size()));
            List<String> keys = chunk.stream().map(id -> PREFIX + id).toList();
            List<String> values = redis.opsForValue().multiGet(keys);
            if (values == null) {
                continue;
            }
            for (int index = 0; index < chunk.size(); index++) {
                String json = values.get(index);
                if (json != null) {
                    snapshots.put(chunk.get(index), parse(chunk.get(index), json));
                }
            }
        }
        return snapshots;
    }

    private Snapshot parse(long pointId, String json) {
        try {
            JsonNode node = objectMapper.readTree(json);
            Double value = node.hasNonNull("v") ? node.get("v").asDouble() : null;
            return new Snapshot(pointId, value, node.path("ts").asLong(), node.path("q").asInt(),
                    node.path("rts").asLong());
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("实时快照不是合法 JSON：pointId=" + pointId, ex);
        }
    }
}
