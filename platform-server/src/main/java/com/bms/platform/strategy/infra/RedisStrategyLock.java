package com.bms.platform.strategy.infra;

import com.bms.platform.strategy.app.StrategyLock;
import java.time.Duration;
import java.util.List;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.script.RedisScript;

/**
 * 策略执行锁的 Redis 实现；Redis 不可用时跳过本轮执行，避免重复下发。
 */
public class RedisStrategyLock implements StrategyLock {

    private static final String PREFIX = "lock:strategy:";

    private static final RedisScript<Long> RELEASE_SCRIPT = new DefaultRedisScript<>(
            "if redis.call('get', KEYS[1]) == ARGV[1] then return redis.call('del', KEYS[1]) else return 0 end",
            Long.class);

    private final StringRedisTemplate redis;

    public RedisStrategyLock(StringRedisTemplate redis) {
        this.redis = redis;
    }

    @Override
    public String tryLock(String key, Duration ttl) {
        String token = java.util.UUID.randomUUID().toString();
        try {
            boolean locked = Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(PREFIX + key, token, ttl));
            return locked ? token : null;
        } catch (DataAccessException ex) {
            return null;
        }
    }

    @Override
    public void unlock(String key, String token) {
        try {
            redis.execute(RELEASE_SCRIPT, List.of(PREFIX + key), token);
        } catch (DataAccessException ex) {
            // 锁会在 TTL 后自动释放，忽略释放失败
        }
    }
}
