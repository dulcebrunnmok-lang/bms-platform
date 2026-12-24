package com.bms.platform.alarm.infra;

import com.bms.platform.alarm.app.GatewayStatusSource;
import java.util.Map;
import java.util.Optional;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

/**
 * {@link GatewayStatusSource} 的 Redis 实现：读取 {@code rt:gw:{id}} 的 {@code status} 字段。
 */
@Service
public class RedisGatewayStatusSource implements GatewayStatusSource {

    private static final String PREFIX = "rt:gw:";

    private static final String ONLINE = "ONLINE";

    private final StringRedisTemplate redis;

    public RedisGatewayStatusSource(StringRedisTemplate redis) {
        this.redis = redis;
    }

    @Override
    public Optional<Boolean> online(long gatewayId) {
        Map<Object, Object> hash = redis.opsForHash().entries(PREFIX + gatewayId);
        if (hash == null || hash.isEmpty()) {
            return Optional.empty();
        }
        Object status = hash.get("status");
        if (status == null) {
            return Optional.empty();
        }
        return Optional.of(ONLINE.equals(String.valueOf(status)));
    }
}
