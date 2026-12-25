package com.bms.platform.strategy.app;

import com.bms.platform.control.api.AutomationCommandApi;
import org.springframework.stereotype.Component;

/**
 * 通过 M06 的自动化控制入口下发场景/日程动作。
 */
@Component
public class AutomationSceneCommandGateway implements SceneCommandGateway {

    private final AutomationCommandApi automationCommandApi;

    public AutomationSceneCommandGateway(AutomationCommandApi automationCommandApi) {
        this.automationCommandApi = automationCommandApi;
    }

    @Override
    public void write(long projectId, long userId, long pointId, Object value, TriggerSource source,
            String reason) {
        if (source == TriggerSource.SCHEDULE) {
            automationCommandApi.writeForSchedule(projectId, userId, pointId, value, reason);
            return;
        }
        automationCommandApi.writeForScene(projectId, userId, pointId, value, reason);
    }
}
