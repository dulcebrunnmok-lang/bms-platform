package com.bms.platform.realtime.app.ws;

import com.bms.platform.realtime.api.RealtimeErrorCode;
import com.bms.platform.shared.error.BizException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.stereotype.Service;

/**
 * 订阅集合管理（api-design.md 5.2）：不按点位建主题，而是记录“连接 → 视图 → 点位集合”，
 * 收到变化事件时反查该点位被哪些视图订阅，只推送本地有订阅的部分（修订 C1）。
 *
 * <p>限额：每个视图最多 2000 个点位、每个连接最多 5 个视图、每个用户最多 5 个连接。
 */
@Service
public class RealtimeSubscriptionRegistry {

    public static final int MAX_POINTS_PER_VIEW = 2000;

    public static final int MAX_VIEWS_PER_CONNECTION = 5;

    public static final int MAX_CONNECTIONS_PER_USER = 5;

    /** sessionId → 连接信息。 */
    private final Map<String, Connection> connections = new ConcurrentHashMap<>();

    /** 每个用户当前的连接数。 */
    private final Map<Long, AtomicInteger> connectionsPerUser = new ConcurrentHashMap<>();

    /** pointId → 订阅位置，用于事件反查。 */
    private final Map<Long, Set<SubscriptionRef>> pointIndex = new ConcurrentHashMap<>();

    /**
     * 注册连接；同一用户超过 {@link #MAX_CONNECTIONS_PER_USER} 时返回 false（拒绝 CONNECT）。
     */
    public boolean registerConnection(RealtimePrincipal principal) {
        AtomicInteger counter = connectionsPerUser.computeIfAbsent(principal.userId(),
                userId -> new AtomicInteger());
        if (counter.incrementAndGet() > MAX_CONNECTIONS_PER_USER) {
            counter.decrementAndGet();
            return false;
        }
        connections.put(principal.sessionId(), new Connection(principal.userId(), principal.projectId()));
        return true;
    }

    /** 断开连接：移除该会话的全部视图与索引。 */
    public void removeConnection(String sessionId) {
        Connection connection = connections.remove(sessionId);
        if (connection == null) {
            return;
        }
        connectionsPerUser.computeIfPresent(connection.userId(), (userId, counter) -> {
            int remaining = counter.decrementAndGet();
            return remaining <= 0 ? null : counter;
        });
        Set.copyOf(connection.views()).forEach(viewId -> removeView(sessionId, viewId));
    }

    /**
     * 订阅或更新视图的点位集合。
     *
     * @throws BizException 视图数超过 {@link #MAX_VIEWS_PER_CONNECTION}
     */
    public void subscribe(RealtimePrincipal principal, String viewId, Set<Long> pointIds) {
        Connection connection = connections.get(principal.sessionId());
        if (connection == null) {
            throw new BizException(RealtimeErrorCode.SUBSCRIPTION_REJECTED, "连接已失效，请重连");
        }
        boolean newView = !connection.views().contains(viewId);
        if (newView && connection.views().size() >= MAX_VIEWS_PER_CONNECTION) {
            throw new BizException(RealtimeErrorCode.SUBSCRIPTION_REJECTED,
                    "每个连接最多订阅 " + MAX_VIEWS_PER_CONNECTION + " 个视图");
        }
        removeView(principal.sessionId(), viewId);
        connection.views().add(viewId);
        for (Long pointId : pointIds) {
            pointIndex.computeIfAbsent(pointId, key -> ConcurrentHashMap.newKeySet())
                    .add(new SubscriptionRef(principal.sessionId(), viewId));
        }
    }

    /** 取消订阅。 */
    public void unsubscribe(RealtimePrincipal principal, String viewId) {
        Connection connection = connections.get(principal.sessionId());
        if (connection == null) {
            return;
        }
        connection.views().remove(viewId);
        removeView(principal.sessionId(), viewId);
    }

    /** 订阅了该点位的视图（用于变化事件过滤）。 */
    public Set<SubscriptionRef> subscribers(long pointId) {
        Set<SubscriptionRef> refs = pointIndex.get(pointId);
        return refs == null ? Set.of() : Set.copyOf(refs);
    }

    /** 仍有订阅的项目（决定本节点需要消费哪些事件流）。 */
    public Set<Long> activeProjects() {
        Set<Long> projects = new LinkedHashSet<>();
        connections.values().forEach(connection -> {
            if (!connection.views().isEmpty()) {
                projects.add(connection.projectId());
            }
        });
        return projects;
    }

    public Optional<Connection> connection(String sessionId) {
        return Optional.ofNullable(connections.get(sessionId));
    }

    public int connectionCount(long userId) {
        AtomicInteger counter = connectionsPerUser.get(userId);
        return counter == null ? 0 : counter.get();
    }

    /** 当前会话的视图 ID（测试与清理任务使用）。 */
    public List<String> viewIds(String sessionId) {
        Connection connection = connections.get(sessionId);
        return connection == null ? List.of() : List.copyOf(connection.views());
    }

    private void removeView(String sessionId, String viewId) {
        SubscriptionRef ref = new SubscriptionRef(sessionId, viewId);
        pointIndex.entrySet().removeIf(entry -> {
            Set<SubscriptionRef> refs = entry.getValue();
            refs.remove(ref);
            return refs.isEmpty();
        });
    }

    /** 连接信息。 */
    public record Connection(long userId, long projectId, Set<String> views) {

        Connection(long userId, long projectId) {
            this(userId, projectId, ConcurrentHashMap.newKeySet());
        }
    }

    /**
     * 订阅位置（会话 + 视图）。
     */
    public record SubscriptionRef(String sessionId, String viewId) {
    }

    /** 测试辅助：清空全部订阅。 */
    void clear() {
        connections.clear();
        connectionsPerUser.clear();
        pointIndex.clear();
    }

    /** 调试用：当前索引规模。 */
    int indexedPointCount() {
        return pointIndex.size();
    }

    /** 调试用：把索引键按升序返回。 */
    List<Long> indexedPoints() {
        List<Long> points = new ArrayList<>(pointIndex.keySet());
        points.sort(Long::compareTo);
        return points;
    }
}
