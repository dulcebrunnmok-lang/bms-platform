package com.bms.platform.alarm.app;

import com.bms.platform.alarm.app.view.AlarmEventView;
import com.bms.platform.iam.api.DataScopeService;
import com.bms.platform.iam.api.ProjectMemberLookup;
import org.springframework.stereotype.Component;

/**
 * 站内通知：按用户数据权限过滤后推送到 {@code /user/queue/alarms}。
 */
@Component
public class InAppNotificationChannel implements NotificationChannel {

    public static final String KIND = "IN_APP";

    private final AlarmPushPort pushPort;

    private final ProjectMemberLookup projectMemberLookup;

    private final DataScopeService dataScopeService;

    public InAppNotificationChannel(AlarmPushPort pushPort, ProjectMemberLookup projectMemberLookup,
            DataScopeService dataScopeService) {
        this.pushPort = pushPort;
        this.projectMemberLookup = projectMemberLookup;
        this.dataScopeService = dataScopeService;
    }

    @Override
    public String kind() {
        return KIND;
    }

    @Override
    public void send(NotificationMessage message) {
        AlarmEventView event = message.event();
        for (Long userId : projectMemberLookup.userIds(event.projectId())) {
            if (visible(userId, event)) {
                pushPort.push(userId, event);
            }
        }
    }

    private boolean visible(long userId, AlarmEventView event) {
        if (dataScopeService.canAccessWholeProject(userId, event.projectId())) {
            return true;
        }
        return event.spaceId() != null
                && dataScopeService.isSpaceVisible(userId, event.projectId(), event.spaceId());
    }
}
