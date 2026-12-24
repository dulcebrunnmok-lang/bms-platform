package com.bms.ingest.infra;

import com.bms.ingest.app.GatewayStatusStore;
import com.bms.ingest.domain.ChannelStatus;
import com.bms.ingest.domain.GatewaySnapshot;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.StringRedisTemplate;

/**
 * 网关状态的 Redis 哈希实现（domain-model 第 11 节）：{@code rt:gw:{gatewayId}}。
 *
 * <p>字段：status、reason、lastSeen、appliedCfgVer、swVer、clockOffsetMs、uptimeS、
 * cpuPct、memPct、diskPct、backlog、channels（JSON 数组）。
 */
public class RedisGatewayStatusStore implements GatewayStatusStore {

    private static final String PREFIX = "rt:gw:";

    private final StringRedisTemplate redis;
    private final ObjectMapper objectMapper;

    public RedisGatewayStatusStore(StringRedisTemplate redis, ObjectMapper objectMapper) {
        this.redis = redis;
        this.objectMapper = objectMapper;
    }

    @Override
    public void save(GatewaySnapshot snapshot) {
        Map<String, String> hash = new LinkedHashMap<>();
        hash.put("status", snapshot.state());
        put(hash, "reason", snapshot.reason());
        hash.put("lastSeen", Long.toString(snapshot.lastSeenMillis()));
        put(hash, "appliedCfgVer", snapshot.appliedCfgVer());
        put(hash, "swVer", snapshot.swVer());
        put(hash, "clockOffsetMs", snapshot.clockOffsetMs());
        put(hash, "uptimeS", snapshot.uptimeS());
        put(hash, "cpuPct", snapshot.cpuPct());
        put(hash, "memPct", snapshot.memPct());
        put(hash, "diskPct", snapshot.diskPct());
        put(hash, "backlog", snapshot.backlog());
        hash.put("channels", channelsJson(snapshot.channels()));
        redis.opsForHash().putAll(PREFIX + snapshot.gatewayId(), hash);
    }

    @Override
    public List<GatewaySnapshot> snapshotAll() {
        List<String> keys = new ArrayList<>();
        try (Cursor<String> cursor = redis.scan(ScanOptions.scanOptions().match(PREFIX + "*").count(1000).build())) {
            while (cursor.hasNext()) {
                keys.add(cursor.next());
            }
        }
        List<GatewaySnapshot> snapshots = new ArrayList<>(keys.size());
        for (String key : keys) {
            Map<Object, Object> hash = redis.opsForHash().entries(key);
            if (hash.isEmpty()) {
                continue;
            }
            snapshots.add(toSnapshot(key, hash));
        }
        return snapshots;
    }

    private GatewaySnapshot toSnapshot(String key, Map<Object, Object> hash) {
        String lastSeen = text(hash, "lastSeen");
        return new GatewaySnapshot(
                Long.parseLong(key.substring(PREFIX.length())),
                text(hash, "status"),
                text(hash, "reason"),
                lastSeen == null ? 0L : Long.parseLong(lastSeen),
                longOrNull(hash, "appliedCfgVer"),
                text(hash, "swVer"),
                longOrNull(hash, "clockOffsetMs"),
                longOrNull(hash, "uptimeS"),
                doubleOrNull(hash, "cpuPct"),
                doubleOrNull(hash, "memPct"),
                doubleOrNull(hash, "diskPct"),
                longOrNull(hash, "backlog"),
                channels(text(hash, "channels")));
    }

    private String channelsJson(List<ChannelStatus> channels) {
        try {
            return objectMapper.writeValueAsString(channels == null ? List.of() : channels);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("通道状态序列化失败", ex);
        }
    }

    private List<ChannelStatus> channels(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<List<ChannelStatus>>() { });
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("通道状态不是合法 JSON", ex);
        }
    }

    private static void put(Map<String, String> hash, String field, Object value) {
        if (value != null) {
            hash.put(field, value.toString());
        }
    }

    private static String text(Map<Object, Object> hash, String field) {
        Object value = hash.get(field);
        return value == null ? null : value.toString();
    }

    private static Long longOrNull(Map<Object, Object> hash, String field) {
        String value = text(hash, field);
        return value == null ? null : Long.valueOf(value);
    }

    private static Double doubleOrNull(Map<Object, Object> hash, String field) {
        String value = text(hash, field);
        return value == null ? null : Double.valueOf(value);
    }
}
