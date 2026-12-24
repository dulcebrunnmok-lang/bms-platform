package com.bms.platform.realtime.infra.ws;

import com.bms.platform.realtime.app.ws.RealtimeEventConsumer;
import com.bms.platform.realtime.app.ws.RealtimePushBuffer;
import com.bms.platform.realtime.app.ws.RealtimeSubscriptionRegistry;
import com.bms.platform.realtime.app.ws.RealtimeSubscriptionRegistry.SubscriptionRef;
import com.bms.platform.realtime.app.ws.RtItem;
import com.bms.platform.realtime.infra.RealtimeProperties;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.connection.stream.Consumer;
import org.springframework.data.redis.connection.stream.MapRecord;
import org.springframework.data.redis.connection.stream.ReadOffset;
import org.springframework.data.redis.connection.stream.StreamOffset;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.stream.StreamListener;
import org.springframework.data.redis.stream.StreamMessageListenerContainer;
import org.springframework.data.redis.stream.StreamMessageListenerContainer.StreamMessageListenerContainerOptions;

/**
 * 变化事件消费者（修订 C1）：每个核心服务节点使用独立消费者组 {@code push-{nodeId}}
 * 消费 {@code ev:pt:{projectId}}，相当于广播，并支持断点续读。
 *
 * <p>只对“本节点有订阅”的项目创建消费者；无订阅的项目停止容器，空闲超过
 * {@code bms.realtime.push.group-idle-timeout}（默认 10 分钟）后删除消费者组。
 * 节点正常停机时删除所有由本节点创建的消费者组。
 */
public class RedisRealtimeEventConsumer implements RealtimeEventConsumer, AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(RedisRealtimeEventConsumer.class);

    private static final String STREAM_PREFIX = "ev:pt:";

    private final StringRedisTemplate redis;

    private final RealtimeSubscriptionRegistry registry;

    private final RealtimePushBuffer pushBuffer;

    private final RealtimeProperties.Push properties;

    private final String group;

    private final Map<Long, ProjectConsumer> consumers = new ConcurrentHashMap<>();

    public RedisRealtimeEventConsumer(StringRedisTemplate redis, RealtimeSubscriptionRegistry registry,
            RealtimePushBuffer pushBuffer, RealtimeProperties.Push properties) {
        this.redis = redis;
        this.registry = registry;
        this.pushBuffer = pushBuffer;
        this.properties = properties;
        this.group = properties.groupName();
    }

    @Override
    public void sync(Set<Long> activeProjects) {
        if (!properties.isConsumerEnabled()) {
            return;
        }
        for (Long projectId : activeProjects) {
            consumers.computeIfAbsent(projectId, this::startConsumer).touch(Instant.now());
        }
        Instant now = Instant.now();
        Duration idleTimeout = properties.getGroupIdleTimeout();
        for (Map.Entry<Long, ProjectConsumer> entry : consumers.entrySet()) {
            long projectId = entry.getKey();
            if (activeProjects.contains(projectId)) {
                continue;
            }
            ProjectConsumer consumer = entry.getValue();
            consumer.stop();
            if (consumer.idleFor(now).compareTo(idleTimeout) >= 0) {
                consumers.remove(projectId);
                destroyGroup(projectId);
                log.info("清理空闲消费者组 group={} projectId={}", group, projectId);
            }
        }
    }

    /** 节点停机：停止容器并删除本节点的消费者组（修订 C1）。 */
    @Override
    public void close() {
        consumers.keySet().forEach(projectId -> {
            ProjectConsumer consumer = consumers.remove(projectId);
            if (consumer != null) {
                consumer.stop();
                destroyGroup(projectId);
            }
        });
    }

    private ProjectConsumer startConsumer(long projectId) {
        String key = STREAM_PREFIX + projectId;
        ensureGroup(key);
        RedisConnectionFactory connectionFactory = redis.getConnectionFactory();
        StreamMessageListenerContainerOptions<String, MapRecord<String, String, String>> options =
                StreamMessageListenerContainerOptions.builder()
                        .pollTimeout(Duration.ofMillis(200))
                        .build();
        StreamMessageListenerContainer<String, MapRecord<String, String, String>> container =
                StreamMessageListenerContainer.create(connectionFactory, options);
        StreamListener<String, MapRecord<String, String, String>> listener =
                record -> dispatch(projectId, record);
        container.receive(Consumer.from(group, properties.getNodeId()),
                StreamOffset.create(key, ReadOffset.lastConsumed()), listener);
        container.start();
        log.info("启动变化事件消费 group={} projectId={} nodeId={}", group, projectId,
                properties.getNodeId());
        return new ProjectConsumer(projectId, container);
    }

    /** 事件分发：只推送给本节点订阅了该点位的视图。 */
    private void dispatch(long projectId, MapRecord<String, String, String> record) {
        Map<String, String> body = record.getValue();
        String rawPointId = body.get("pointId");
        if (rawPointId == null) {
            return;
        }
        long pointId;
        try {
            pointId = Long.parseLong(rawPointId);
        } catch (NumberFormatException ex) {
            log.warn("变化事件缺少合法的 pointId：projectId={} value={}", projectId, rawPointId);
            return;
        }
        Set<SubscriptionRef> subscribers = registry.subscribers(pointId);
        if (subscribers.isEmpty()) {
            return;
        }
        RtItem item = new RtItem(rawPointId, parseLong(body.get("ts")), parseValue(body.get("v")),
                (int) parseLong(body.get("q")));
        for (SubscriptionRef ref : subscribers) {
            pushBuffer.merge(ref.sessionId(), ref.viewId(), item);
        }
    }

    /** 消费者组从最新位置创建（修订 C1：节点启动时从 {@code $} 创建）。 */
    private void ensureGroup(String key) {
        try {
            redis.execute((RedisCallback<String>) connection -> connection.streamCommands()
                    .xGroupCreate(key.getBytes(StandardCharsets.UTF_8), group, ReadOffset.latest(), true));
        } catch (RuntimeException ex) {
            // BUSYGROUP：组已存在（其他实例或上次运行创建）
            log.debug("消费者组已存在 group={} stream={}", group, key);
        }
    }

    private void destroyGroup(long projectId) {
        try {
            redis.opsForStream().destroyGroup(STREAM_PREFIX + projectId, group);
        } catch (RuntimeException ex) {
            log.debug("删除消费者组失败 group={} projectId={}", group, projectId);
        }
    }

    private static Double parseValue(String raw) {
        if (raw == null || "null".equals(raw)) {
            return null;
        }
        try {
            return Double.valueOf(raw);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static long parseLong(String raw) {
        if (raw == null) {
            return 0L;
        }
        try {
            return Long.parseLong(raw);
        } catch (NumberFormatException ex) {
            return 0L;
        }
    }

    /** 单个项目的消费容器与最近活跃时间。 */
    private static final class ProjectConsumer {

        private final long projectId;

        private final StreamMessageListenerContainer<String, MapRecord<String, String, String>> container;

        private volatile Instant lastActive;

        private ProjectConsumer(long projectId,
                StreamMessageListenerContainer<String, MapRecord<String, String, String>> container) {
            this.projectId = projectId;
            this.container = container;
            this.lastActive = Instant.now();
        }

        void touch(Instant now) {
            if (container.isRunning()) {
                lastActive = now;
            } else {
                container.start();
                lastActive = now;
            }
        }

        Duration idleFor(Instant now) {
            return Duration.between(lastActive, now);
        }

        void stop() {
            if (container.isRunning()) {
                container.stop();
            }
        }

        @Override
        public String toString() {
            return "ProjectConsumer[projectId=" + projectId + "]";
        }
    }
}
