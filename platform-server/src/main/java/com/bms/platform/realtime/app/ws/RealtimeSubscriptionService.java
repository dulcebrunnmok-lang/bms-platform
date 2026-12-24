package com.bms.platform.realtime.app.ws;

import com.bms.platform.asset.api.PointRef;
import com.bms.platform.realtime.app.RealtimeAccessGuard;
import com.bms.platform.realtime.app.RealtimeSnapshotReader;
import com.bms.platform.realtime.domain.Snapshot;
import com.bms.platform.shared.error.BizException;
import java.time.Instant;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

/**
 * 实时订阅（api-design.md 5.2）。
 *
 * <p>订阅后先推送当前快照，之后的变化值由 {@link RealtimePushBuffer} 每 500 ms 合并推送；
 * 无权访问的点位直接忽略，并在回执 {@link RtAckMessage} 中列出。
 */
@Service
public class RealtimeSubscriptionService {

    private final RealtimeAccessGuard accessGuard;

    private final RealtimeSubscriptionRegistry registry;

    private final RealtimeSnapshotReader snapshotReader;

    private final RealtimePushChannel pushChannel;

    private final RealtimePushBuffer pushBuffer;

    public RealtimeSubscriptionService(RealtimeAccessGuard accessGuard, RealtimeSubscriptionRegistry registry,
            RealtimeSnapshotReader snapshotReader, RealtimePushChannel pushChannel, RealtimePushBuffer pushBuffer) {
        this.accessGuard = accessGuard;
        this.registry = registry;
        this.snapshotReader = snapshotReader;
        this.pushChannel = pushChannel;
        this.pushBuffer = pushBuffer;
    }

    public void subscribe(RealtimePrincipal principal, String viewId, List<Long> pointIds) {
        if (viewId == null || viewId.isBlank()) {
            pushChannel.pushToUser(principal.userId(), RtAckMessage.rejected(viewId, "viewId 不能为空"));
            return;
        }
        if (principal.expired(Instant.now())) {
            pushChannel.pushToUser(principal.userId(),
                    RtAckMessage.rejected(viewId, "登录已过期，请刷新 Token 后重连"));
            return;
        }
        if (pointIds.size() > RealtimeSubscriptionRegistry.MAX_POINTS_PER_VIEW) {
            pushChannel.pushToUser(principal.userId(), RtAckMessage.rejected(viewId,
                    "每个视图最多 " + RealtimeSubscriptionRegistry.MAX_POINTS_PER_VIEW + " 个点位"));
            return;
        }
        List<PointRef> accessible = accessGuard.accessiblePoints(principal.projectId(), principal.userId(),
                pointIds);
        Set<Long> accepted = accessible.stream().map(PointRef::id)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        List<String> ignored = pointIds.stream()
                .filter(pointId -> !accepted.contains(pointId))
                .distinct()
                .map(String::valueOf)
                .toList();
        try {
            registry.subscribe(principal, viewId, accepted);
        } catch (BizException ex) {
            pushChannel.pushToUser(principal.userId(), RtAckMessage.rejected(viewId, ex.getMessage()));
            return;
        }
        Map<Long, Snapshot> snapshots = snapshotReader.read(accepted);
        List<RtItem> items = snapshots.values().stream()
                .sorted(Comparator.comparingLong(Snapshot::pointId))
                .map(snapshot -> new RtItem(Long.toString(snapshot.pointId()), snapshot.tsMillis(),
                        snapshot.value(), snapshot.quality()))
                .toList();
        pushChannel.pushToUser(principal.userId(), new RtPushMessage(viewId, items));
        pushChannel.pushToUser(principal.userId(), RtAckMessage.accepted(viewId, accepted.size(), ignored));
    }

    public void unsubscribe(RealtimePrincipal principal, String viewId) {
        registry.unsubscribe(principal, viewId);
        pushBuffer.removeView(principal.sessionId(), viewId);
    }
}
