package com.bms.platform.alarm.app;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.bms.platform.alarm.app.view.AlarmEventView;
import com.bms.platform.alarm.domain.AlarmStatus;
import com.bms.platform.iam.api.DataScopeService;
import com.bms.platform.iam.api.ProjectMemberLookup;
import java.time.OffsetDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * T34 验收：站内通知必须按用户数据权限过滤（空间子树外的用户收不到）。
 */
@ExtendWith(MockitoExtension.class)
class InAppNotificationChannelTest {

    private static final long PROJECT_ID = 1L;

    @Mock
    private AlarmPushPort pushPort;

    @Mock
    private ProjectMemberLookup projectMemberLookup;

    @Mock
    private DataScopeService dataScopeService;

    @Test
    void send_shouldOnlyPushToUsersWhoCanSeeTheSpace() {
        when(projectMemberLookup.userIds(PROJECT_ID)).thenReturn(List.of(1L, 2L, 3L));
        when(dataScopeService.canAccessWholeProject(1L, PROJECT_ID)).thenReturn(true);
        when(dataScopeService.canAccessWholeProject(2L, PROJECT_ID)).thenReturn(false);
        when(dataScopeService.isSpaceVisible(2L, PROJECT_ID, 10L)).thenReturn(true);
        when(dataScopeService.canAccessWholeProject(3L, PROJECT_ID)).thenReturn(false);
        when(dataScopeService.isSpaceVisible(3L, PROJECT_ID, 10L)).thenReturn(false);

        InAppNotificationChannel channel = new InAppNotificationChannel(pushPort, projectMemberLookup,
                dataScopeService);
        AlarmEventView event = event(10L);
        channel.send(new NotificationMessage(event, "默认站内通知", false, List.of()));

        verify(pushPort).push(1L, event);
        verify(pushPort).push(2L, event);
        verify(pushPort, never()).push(3L, event);
    }

    @Test
    void gatewayAlarmWithoutSpace_shouldReachOnlyWholeProjectUsers() {
        when(projectMemberLookup.userIds(PROJECT_ID)).thenReturn(List.of(1L, 2L));
        when(dataScopeService.canAccessWholeProject(1L, PROJECT_ID)).thenReturn(true);
        when(dataScopeService.canAccessWholeProject(2L, PROJECT_ID)).thenReturn(false);

        InAppNotificationChannel channel = new InAppNotificationChannel(pushPort, projectMemberLookup,
                dataScopeService);
        AlarmEventView event = event(null);
        channel.send(new NotificationMessage(event, "默认站内通知", false, List.of()));

        verify(pushPort).push(1L, event);
        verify(pushPort, never()).push(eq(2L), any());
    }

    private static AlarmEventView event(Long spaceId) {
        return new AlarmEventView(1001L, PROJECT_ID, 1L, 9001L, 700L, spaceId, 501L, 2,
                AlarmStatus.ACTIVE_UNACK, 31d, OffsetDateTime.now(), null, null, null, null, null, 1,
                "RULE", null, null, "规则", "送风温度");
    }
}
