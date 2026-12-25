package com.bms.platform.energy.infra;

import com.bms.platform.energy.app.CalculationLock;
import java.time.Duration;
import java.util.List;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.script.RedisScript;

/**
 * 计算任务锁的 Redis 实现（energy-calculation.md 第 10 节）。
 *
 * <p>Redis 不可用时返回“未取到锁”，宁可跳过本轮计算也不并发重复计算。
 */
public class RedisCalculationLock implements CalculationLock {

    private static final String PREFIX = "lock:energy:";

    private static final RedisScript<Long> RELEASE_SCRIPT = new DefaultRedisScript<>(
            "if redis.call('get', KEYS[1]) == ARGV[1] then return redis.call('del', KEYS[1]) else return 0 end",
            Long.class);

    private final StringRedisTemplate redis;

    public RedisCalculationLock(StringRedisTemplate redis) {
        this.redis = redis;
    }

    @Override
    public String tryLock(String key, Duration ttl) {
        String token = token();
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

    /** 生成锁的持有者标识（与 {@link #unlock} 配对使用）。 */
    public static String token() {
        return java.util.UUID.randomUUID().toString();
    }
}
