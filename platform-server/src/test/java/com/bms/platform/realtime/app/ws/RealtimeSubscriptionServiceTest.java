package com.bms.platform.realtime.app.ws;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.bms.platform.asset.api.PointRef;
import com.bms.platform.realtime.app.RealtimeAccessGuard;
import com.bms.platform.realtime.app.RealtimeSnapshotReader;
import com.bms.platform.realtime.domain.Snapshot;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * 订阅流程（api-design.md 5.2）：快照优先、无权点位进入回执、限额拒绝。
 */
class RealtimeSubscriptionServiceTest {

    private static final long USER_ID = 1001L;

    private static final long PROJECT_ID = 1L;

    private RealtimeSubscriptionRegistry registry;

    private RecordingPushChannel channel;

    private RealtimePushBuffer buffer;

    private RealtimeAccessGuard accessGuard;

    private RealtimeSnapshotReader snapshotReader;

    private RealtimeSubscriptionService service;

    private RealtimePrincipal principal;

    @BeforeEach
    void setUp() {
        registry = new RealtimeSubscriptionRegistry();
        channel = new RecordingPushChannel();
        buffer = new RealtimePushBuffer(registry, channel);
        accessGuard = mock(RealtimeAccessGuard.class);
        snapshotReader = mock(RealtimeSnapshotReader.class);
        service = new RealtimeSubscriptionService(accessGuard, registry, snapshotReader, channel, buffer);
        principal = new RealtimePrincipal(USER_ID, PROJECT_ID, "s1", Instant.now().plusSeconds(600),
                List.of("rt:value:read"));
        registry.registerConnection(principal);
    }

    @Test
    void subscribe_shouldPushSnapshotThenAckWithIgnoredPoints() {
        when(accessGuard.accessiblePoints(PROJECT_ID, USER_ID, List.of(1L, 2L))).thenReturn(List.of(
                new PointRef(1L, 10L, "ANALOG", "degC")));
        when(snapshotReader.read(any())).thenReturn(Map.of(
                1L, new Snapshot(1L, 21.5D, 1000L, 0, 1000L)));

        service.subscribe(principal, "v1", List.of(1L, 2L));

        assertThat(channel.payloads).hasSize(2);
        assertThat(channel.messages)
                .containsExactly(new RtPushMessage("v1", List.of(new RtItem("1", 1000L, 21.5D, 0))));
        assertThat(channel.payloads.get(1)).isEqualTo(RtAckMessage.accepted("v1", 1, List.of("2")));
        assertThat(registry.subscribers(1L)).hasSize(1);
        assertThat(registry.subscribers(2L)).isEmpty();
    }

    @Test
    void subscribe_whenPointCountExceedsLimit_shouldRejectWithoutQuerying() {
        List<Long> pointIds = IntStream.rangeClosed(1, RealtimeSubscriptionRegistry.MAX_POINTS_PER_VIEW + 1)
                .mapToObj(Long::valueOf)
                .toList();

        service.subscribe(principal, "v1", pointIds);

        assertThat(channel.payloads).hasSize(1);
        RtAckMessage ack = (RtAckMessage) channel.payloads.get(0);
        assertThat(ack.reason()).contains("2000");
        verify(accessGuard, never()).accessiblePoints(anyLong(), anyLong(), anyList());
        verify(snapshotReader, never()).read(any());
    }

    @Test
    void subscribe_whenViewLimitReached_shouldAckReason() {
        when(accessGuard.accessiblePoints(anyLong(), anyLong(), anyList())).thenReturn(List.of());
        when(snapshotReader.read(any())).thenReturn(Map.of());
        for (int index = 0; index < RealtimeSubscriptionRegistry.MAX_VIEWS_PER_CONNECTION; index++) {
            service.subscribe(principal, "v" + index, List.of(1L));
        }
        channel.payloads.clear();

        service.subscribe(principal, "v-overflow", List.of(1L));

        assertThat(channel.payloads).hasSize(1);
        RtAckMessage ack = (RtAckMessage) channel.payloads.get(0);
        assertThat(ack.reason()).contains("视图");
        assertThat(registry.viewIds("s1")).hasSize(RealtimeSubscriptionRegistry.MAX_VIEWS_PER_CONNECTION);
    }

    @Test
    void unsubscribe_shouldRemoveViewFromRegistryAndBuffer() {
        when(accessGuard.accessiblePoints(anyLong(), anyLong(), anyList())).thenReturn(List.of(
                new PointRef(1L, 10L, "ANALOG", "degC")));
        when(snapshotReader.read(any())).thenReturn(Map.of());
        service.subscribe(principal, "v1", List.of(1L));
        buffer.merge("s1", "v1", new RtItem("1", 1000L, 20.0D, 0));

        service.unsubscribe(principal, "v1");

        assertThat(registry.subscribers(1L)).isEmpty();
        assertThat(buffer.flush()).isZero();
    }

    /** 记录推送内容的内存实现。 */
    static final class RecordingPushChannel implements RealtimePushChannel {

        private final List<Object> payloads = new ArrayList<>();

        private final List<RtPushMessage> messages = new ArrayList<>();

        @Override
        public void pushToUser(long userId, Object payload) {
            payloads.add(payload);
            if (payload instanceof RtPushMessage message) {
                messages.add(message);
            }
        }
    }
}
