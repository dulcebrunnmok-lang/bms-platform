package com.bms.platform.realtime.app.ws;

import java.util.Set;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 推送定时任务（api-design.md 5.2、修订 C1）：
 * <ul>
 *   <li>每 500 ms 合并推送一次变化值；</li>
 *   <li>每 30 秒同步事件流消费者，无订阅的项目停止消费并清理消费者组。</li>
 * </ul>
 */
@Component
public class RealtimePushScheduler {

    private final RealtimePushBuffer pushBuffer;

    private final RealtimeEventConsumer eventConsumer;

    private final RealtimeSubscriptionRegistry registry;

    public RealtimePushScheduler(RealtimePushBuffer pushBuffer, RealtimeEventConsumer eventConsumer,
            RealtimeSubscriptionRegistry registry) {
        this.pushBuffer = pushBuffer;
        this.eventConsumer = eventConsumer;
        this.registry = registry;
    }

    @Scheduled(fixedDelayString = "${bms.realtime.push.flush-interval:500}")
    public void flush() {
        pushBuffer.flush();
    }

    @Scheduled(fixedDelayString = "${bms.realtime.push.sync-interval:30000}")
    public void syncConsumers() {
        Set<Long> activeProjects = registry.activeProjects();
        eventConsumer.sync(activeProjects);
    }
}
