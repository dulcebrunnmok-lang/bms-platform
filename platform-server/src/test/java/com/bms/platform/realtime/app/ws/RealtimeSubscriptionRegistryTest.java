package com.bms.platform.realtime.app.ws;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.bms.platform.realtime.api.RealtimeErrorCode;
import com.bms.platform.shared.error.BizException;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * 订阅集合管理与限额（api-design.md 5.2）。
 */
class RealtimeSubscriptionRegistryTest {

    private static final long USER_ID = 1001L;

    private static final long OTHER_USER_ID = 1002L;

    private RealtimeSubscriptionRegistry registry;

    @BeforeEach
    void setUp() {
        registry = new RealtimeSubscriptionRegistry();
    }

    @Test
    void registerConnection_shouldRejectSixthConnectionOfSameUser() {
        for (int index = 0; index < RealtimeSubscriptionRegistry.MAX_CONNECTIONS_PER_USER; index++) {
            assertThat(registry.registerConnection(principal(USER_ID, "s" + index))).isTrue();
        }
        assertThat(registry.registerConnection(principal(USER_ID, "s-x"))).isFalse();
        assertThat(registry.connectionCount(USER_ID)).isEqualTo(5);
        // 其他用户不受影响
        assertThat(registry.registerConnection(principal(OTHER_USER_ID, "s-other"))).isTrue();
    }

    @Test
    void subscribe_shouldRejectSixthViewOfConnection() {
        registry.registerConnection(principal(USER_ID, "s1"));
        RealtimePrincipal principal = principal(USER_ID, "s1");
        for (int index = 0; index < RealtimeSubscriptionRegistry.MAX_VIEWS_PER_CONNECTION; index++) {
            registry.subscribe(principal, "v" + index, Set.of((long) index));
        }
        assertThatThrownBy(() -> registry.subscribe(principal, "v-x", Set.of(100L)))
                .isInstanceOfSatisfying(BizException.class,
                        ex -> assertThat(ex.errorCode()).isEqualTo(RealtimeErrorCode.SUBSCRIPTION_REJECTED));
        // 更新已存在的视图不算新增
        registry.subscribe(principal, "v0", Set.of(200L));
        assertThat(registry.subscribers(200L)).containsExactly(new RealtimeSubscriptionRegistry.SubscriptionRef("s1", "v0"));
    }

    @Test
    void subscribe_shouldReplacePointSetOfSameView() {
        registry.registerConnection(principal(USER_ID, "s1"));
        RealtimePrincipal principal = principal(USER_ID, "s1");

        registry.subscribe(principal, "v1", Set.of(1L, 2L));
        registry.subscribe(principal, "v1", Set.of(3L));

        assertThat(registry.subscribers(1L)).isEmpty();
        assertThat(registry.subscribers(3L))
                .containsExactly(new RealtimeSubscriptionRegistry.SubscriptionRef("s1", "v1"));
    }

    @Test
    void unsubscribeAndDisconnect_shouldCleanIndex() {
        registry.registerConnection(principal(USER_ID, "s1"));
        registry.registerConnection(principal(USER_ID, "s2"));
        RealtimePrincipal first = principal(USER_ID, "s1");
        RealtimePrincipal second = principal(USER_ID, "s2");
        registry.subscribe(first, "v1", Set.of(1L));
        registry.subscribe(second, "v2", Set.of(1L, 2L));

        assertThat(registry.subscribers(1L)).hasSize(2);

        registry.unsubscribe(first, "v1");
        assertThat(registry.subscribers(1L))
                .containsExactly(new RealtimeSubscriptionRegistry.SubscriptionRef("s2", "v2"));
        assertThat(registry.activeProjects()).containsExactly(1L);

        registry.removeConnection("s2");
        assertThat(registry.subscribers(1L)).isEmpty();
        assertThat(registry.subscribers(2L)).isEmpty();
        assertThat(registry.connectionCount(USER_ID)).isEqualTo(1);

        registry.removeConnection("s1");
        assertThat(registry.connectionCount(USER_ID)).isZero();
        assertThat(registry.activeProjects()).isEmpty();
    }

    @Test
    void activeProjects_shouldOnlyContainProjectsWithSubscriptions() {
        registry.registerConnection(principal(USER_ID, "s1"));
        registry.registerConnection(principal(OTHER_USER_ID, "s2"));

        assertThat(registry.activeProjects()).isEmpty();

        registry.subscribe(principal(USER_ID, "s1"), "v1", Set.of(1L));
        assertThat(registry.activeProjects()).containsExactly(1L);
    }

    @Test
    void indexedPoints_shouldBeSortedForDiagnostics() {
        registry.registerConnection(principal(USER_ID, "s1"));
        registry.subscribe(principal(USER_ID, "s1"), "v1", Set.of(30L, 10L, 20L));

        assertThat(registry.indexedPoints()).containsExactly(10L, 20L, 30L);
        assertThat(registry.indexedPointCount()).isEqualTo(3);
        assertThat(registry.viewIds("s1")).containsExactly("v1");
    }

    private static RealtimePrincipal principal(long userId, String sessionId) {
        return new RealtimePrincipal(userId, 1L, sessionId, Instant.now().plusSeconds(600), List.of("rt:value:read"));
    }
}
