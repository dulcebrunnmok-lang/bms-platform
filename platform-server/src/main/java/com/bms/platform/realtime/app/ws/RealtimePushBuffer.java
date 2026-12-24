package com.bms.platform.realtime.app.ws;

import com.bms.platform.realtime.app.ws.RealtimeSubscriptionRegistry.Connection;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Service;

/**
 * 推送合并缓冲（api-design.md 5.2）：同一点位在 500 ms 内多次变化时只推送最后一个值。
 *
 * <p>缓冲按“会话 + 视图”隔离；{@link #flush()} 由定时任务每 500 ms 调用一次。
 */
@Service
public class RealtimePushBuffer {

    private final RealtimeSubscriptionRegistry registry;

    private final RealtimePushChannel pushChannel;

    /** sessionId → viewId → (pointId → 最新值)。 */
    private final Map<String, Map<String, Map<Long, RtItem>>> pending = new ConcurrentHashMap<>();

    public RealtimePushBuffer(RealtimeSubscriptionRegistry registry, RealtimePushChannel pushChannel) {
        this.registry = registry;
        this.pushChannel = pushChannel;
    }

    /** 合并一个变化值；同一窗口内后到的值覆盖先到的值。 */
    public void merge(String sessionId, String viewId, RtItem item) {
        pending.computeIfAbsent(sessionId, key -> new ConcurrentHashMap<>())
                .computeIfAbsent(viewId, key -> Collections.synchronizedMap(new LinkedHashMap<>()))
                .put(Long.parseLong(item.pointId()), item);
    }

    /** 会话断开时丢弃未推送的缓冲。 */
    public void removeSession(String sessionId) {
        pending.remove(sessionId);
    }

    /** 取消视图时丢弃该视图的缓冲。 */
    public void removeView(String sessionId, String viewId) {
        Map<String, Map<Long, RtItem>> views = pending.get(sessionId);
        if (views != null) {
            views.remove(viewId);
        }
    }

    /** 立即推送并清空缓冲；返回本次推送的消息数（测试与指标使用）。 */
    public int flush() {
        int sent = 0;
        for (Map.Entry<String, Map<String, Map<Long, RtItem>>> sessionEntry : pending.entrySet()) {
            String sessionId = sessionEntry.getKey();
            Connection connection = registry.connection(sessionId).orElse(null);
            if (connection == null) {
                pending.remove(sessionId);
                continue;
            }
            for (Map.Entry<String, Map<Long, RtItem>> viewEntry : sessionEntry.getValue().entrySet()) {
                List<RtItem> items;
                Map<Long, RtItem> values = viewEntry.getValue();
                synchronized (values) {
                    if (values.isEmpty()) {
                        continue;
                    }
                    items = new ArrayList<>(values.values());
                    values.clear();
                }
                pushChannel.pushToUser(connection.userId(),
                        new RtPushMessage(viewEntry.getKey(), items));
                sent++;
            }
        }
        return sent;
    }

    /** 当前待推送的消息视图数（测试使用）。 */
    int pendingViews(String sessionId) {
        Map<String, Map<Long, RtItem>> views = pending.get(sessionId);
        return views == null ? 0 : views.size();
    }
}
