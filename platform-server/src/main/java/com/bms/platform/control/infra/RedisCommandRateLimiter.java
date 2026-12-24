package com.bms.platform.control.infra;

import com.bms.platform.control.api.ControlErrorCode;
import com.bms.platform.control.app.CommandRateLimiter;
import com.bms.platform.control.app.RateLimitDecision;
import com.bms.platform.control.domain.RateLimits;
import com.bms.platform.shared.error.BizException;
import java.time.Duration;
import java.time.Instant;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;

/**
 * 指令限频的 Redis 实现（control-safety.md 第 4 节第 9 步）：
 * 点位写入间隔、每用户每分钟、每项目每秒。
 */
public class RedisCommandRateLimiter implements CommandRateLimiter {

    private static final String POINT_PREFIX = "ctl:rate:pt:";

    private static final String USER_PREFIX = "ctl:rate:user:";

    private static final String PROJECT_PREFIX = "ctl:rate:proj:";

    private final StringRedisTemplate redis;

    public RedisCommandRateLimiter(StringRedisTemplate redis) {
        this.redis = redis;
    }

    @Override
    public RateLimitDecision peek(long projectId, long userId, long pointId, int minIntervalS, RateLimits limits) {
        try {
            return decide(projectId, userId, pointId, minIntervalS, limits);
        } catch (DataAccessException ex) {
            throw unavailable();
        }
    }

    @Override
    public RateLimitDecision acquire(long projectId, long userId, long pointId, int minIntervalS, RateLimits limits) {
        try {
            RateLimitDecision decision = decide(projectId, userId, pointId, minIntervalS, limits);
            if (!decision.allowed()) {
                return decision;
            }
            long now = Instant.now().getEpochSecond();
            if (minIntervalS > 0 && !Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(pointKey(projectId, pointId),
                    Long.toString(now), Duration.ofSeconds(minIntervalS)))) {
                return RateLimitDecision.deny("同一点位的写入间隔不得小于 " + minIntervalS + " 秒");
            }
            String userKey = userKey(projectId, userId, now);
            Long userCount = redis.opsForValue().increment(userKey);
            if (userCount != null && userCount == 1L) {
                redis.expire(userKey, Duration.ofSeconds(90));
            }
            String projectKey = projectKey(projectId, now);
            Long projectCount = redis.opsForValue().increment(projectKey);
            if (projectCount != null && projectCount == 1L) {
                redis.expire(projectKey, Duration.ofSeconds(2));
            }
            return RateLimitDecision.allow();
        } catch (DataAccessException ex) {
            throw unavailable();
        }
    }

    private RateLimitDecision decide(long projectId, long userId, long pointId, int minIntervalS, RateLimits limits) {
        if (minIntervalS > 0 && Boolean.TRUE.equals(redis.hasKey(pointKey(projectId, pointId)))) {
            return RateLimitDecision.deny("同一点位的写入间隔不得小于 " + minIntervalS + " 秒");
        }
        long now = Instant.now().getEpochSecond();
        if (count(userKey(projectId, userId, now)) >= limits.perUserPerMinute()) {
            return RateLimitDecision.deny("每个用户每分钟最多 " + limits.perUserPerMinute() + " 条控制指令");
        }
        if (count(projectKey(projectId, now)) >= limits.perProjectPerSecond()) {
            return RateLimitDecision.deny("每个项目每秒最多 " + limits.perProjectPerSecond() + " 条控制指令");
        }
        return RateLimitDecision.allow();
    }

    private int count(String key) {
        String value = redis.opsForValue().get(key);
        if (value == null) {
            return 0;
        }
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException ex) {
            return 0;
        }
    }

    private static String pointKey(long projectId, long pointId) {
        return POINT_PREFIX + projectId + ":" + pointId;
    }

    private static String userKey(long projectId, long userId, long epochSecond) {
        return USER_PREFIX + projectId + ":" + userId + ":" + (epochSecond / 60);
    }

    private static String projectKey(long projectId, long epochSecond) {
        return PROJECT_PREFIX + projectId + ":" + epochSecond;
    }

    private static BizException unavailable() {
        return new BizException(ControlErrorCode.REDIS_UNAVAILABLE, "控制功能暂不可用：无法读取限频计数（Redis）");
    }
}
