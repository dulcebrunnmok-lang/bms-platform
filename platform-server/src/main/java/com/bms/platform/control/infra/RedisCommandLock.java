package com.bms.platform.control.infra;

import com.bms.platform.control.api.ControlErrorCode;
import com.bms.platform.control.app.CommandLock;
import com.bms.platform.shared.error.BizException;
import java.time.Duration;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.script.RedisScript;

/**
 * 点位指令锁的 Redis 实现（control-safety.md 第 4、5 节）：{@code lock:cmd:{pointId}}。
 *
 * <p>锁值是指令 ID，释放时用 Lua 比较后再删除，避免误删后续指令持有的锁。
 */
public class RedisCommandLock implements CommandLock {

    private static final String PREFIX = "lock:cmd:";

    private static final RedisScript<Long> RELEASE_SCRIPT = new DefaultRedisScript<>(
            "if redis.call('get', KEYS[1]) == ARGV[1] then return redis.call('del', KEYS[1]) else return 0 end",
            Long.class);

    private final StringRedisTemplate redis;

    public RedisCommandLock(StringRedisTemplate redis) {
        this.redis = redis;
    }

    @Override
    public boolean isLocked(long projectId, long pointId) {
        try {
            return Boolean.TRUE.equals(redis.hasKey(key(pointId)));
        } catch (DataAccessException ex) {
            throw unavailable(ex);
        }
    }

    @Override
    public boolean tryLock(long projectId, long pointId, long commandId, Duration ttl) {
        try {
            return Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(key(pointId), Long.toString(commandId), ttl));
        } catch (DataAccessException ex) {
            throw unavailable(ex);
        }
    }

    @Override
    public void unlock(long projectId, long pointId, long commandId) {
        try {
            redis.execute(RELEASE_SCRIPT, java.util.List.of(key(pointId)), Long.toString(commandId));
        } catch (DataAccessException ex) {
            throw unavailable(ex);
        }
    }

    private static String key(long pointId) {
        return PREFIX + pointId;
    }

    private static BizException unavailable(DataAccessException ex) {
        return new BizException(ControlErrorCode.REDIS_UNAVAILABLE, "控制功能暂不可用：无法获取指令锁（Redis）");
    }
}
