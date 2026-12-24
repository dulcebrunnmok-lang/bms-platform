package com.bms.platform.realtime.app.ws;

import java.util.Set;

/**
 * 变化事件消费者（修订 C1）：每个核心服务节点用独立消费者组 {@code push-{nodeId}}
 * 消费本节点有订阅的项目的事件流 {@code ev:pt:{projectId}}。
 */
public interface RealtimeEventConsumer {

    /** 按活跃项目同步消费者：新增项目创建消费者组，不再有订阅的项目停止并清理。 */
    void sync(Set<Long> activeProjects);
}
