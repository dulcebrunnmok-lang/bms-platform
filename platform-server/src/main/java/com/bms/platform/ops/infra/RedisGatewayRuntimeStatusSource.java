package com.bms.platform.ops.infra;

import com.bms.platform.ops.app.GatewayRuntimeStatusSource;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

/**
 * {@link GatewayRuntimeStatusSource} 的 Redis 实现：读取 {@code rt:gw:{id}} 哈希。
 *
 * <p>网关心跳或遗嘱消息到达时由 M04 写入 status，页面轮询即可在 90 秒内看到离线。
 */
@Service
public class RedisGatewayRuntimeStatusSource implements GatewayRuntimeStatusSource {

    private static final String PREFIX = "rt:gw:";

    private static final String ONLINE = "ONLINE";

    private final StringRedisTemplate redis;

    private final ObjectMapper objectMapper;

    public RedisGatewayRuntimeStatusSource(StringRedisTemplate redis, ObjectMapper objectMapper) {
        this.redis = redis;
        this.objectMapper = objectMapper;
    }

    @Override
    public GatewayRuntimeStatus current(long gatewayId) {
        Map<Object, Object> hash = redis.opsForHash().entries(PREFIX + gatewayId);
        if (hash == null || hash.isEmpty()) {
            return new GatewayRuntimeStatus(false, null, null, null, null, List.of(), null);
        }
        boolean online = ONLINE.equals(text(hash, "status"));
        Long clockOffset = number(hash, "clockOffsetMs", "clock_offset_ms");
        Integer backlog = integer(hash, "backlog");
        String swVersion = textOrNull(hash, "swVer", "swVersion");
        Long applied = number(hash, "appliedCfgVer", "appliedConfigVersion");
        List<Map<String, Object>> channels = parseChannels(textOrNull(hash, "channels"));
        OffsetDateTime heartbeatAt = heartbeat(textOrNull(hash, "rts", "lastSeenAt", "lastSeen"));
        return new GatewayRuntimeStatus(online, clockOffset, backlog, swVersion, applied, channels,
                heartbeatAt);
    }

    private List<Map<String, Object>> parseChannels(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<List<Map<String, Object>>>() {
            });
        } catch (Exception ex) {
            return List.of();
        }
    }

    private static OffsetDateTime heartbeat(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            long millis = Long.parseLong(raw.trim());
            return OffsetDateTime.ofInstant(Instant.ofEpochMilli(millis), ZoneOffset.UTC);
        } catch (NumberFormatException ex) {
            try {
                return OffsetDateTime.parse(raw.trim());
            } catch (RuntimeException ignored) {
                return null;
            }
        }
    }

    private static String text(Map<Object, Object> hash, String key) {
        Object value = hash.get(key);
        return value == null ? "" : value.toString();
    }

    private static String textOrNull(Map<Object, Object> hash, String... keys) {
        for (String key : keys) {
            Object value = hash.get(key);
            if (value != null && !value.toString().isBlank()) {
                return value.toString();
            }
        }
        return null;
    }

    private static Long number(Map<Object, Object> hash, String... keys) {
        String value = textOrNull(hash, keys);
        if (value == null) {
            return null;
        }
        try {
            return Long.parseLong(value.trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static Integer integer(Map<Object, Object> hash, String key) {
        Long value = number(hash, key);
        return value == null ? null : value.intValue();
    }
}
