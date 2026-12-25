package com.bms.platform.control.app;

import com.bms.platform.control.api.AutomationCommandApi;
import com.bms.platform.control.api.ControlErrorCode;
import com.bms.platform.control.app.view.PrepareView;
import com.bms.platform.control.domain.CommandAction;
import com.bms.platform.control.domain.CommandSource;
import com.bms.platform.shared.error.BizException;
import org.springframework.stereotype.Component;

/**
 * 自动化控制入口实现：先 prepare 取得校验结果与 L2 确认令牌，再以创建人身份正式下发。
 */
@Component
public class ControlAutomationCommandApi implements AutomationCommandApi {

    private final ControlCommandService commandService;

    public ControlAutomationCommandApi(ControlCommandService commandService) {
        this.commandService = commandService;
    }

    @Override
    public void writeForScene(long projectId, long userId, long pointId, Object value, String reason) {
        write(projectId, userId, pointId, value, CommandSource.SCENE, reason);
    }

    @Override
    public void writeForSchedule(long projectId, long userId, long pointId, Object value,
            String reason) {
        write(projectId, userId, pointId, value, CommandSource.SCHEDULE, reason);
    }

    private void write(long projectId, long userId, long pointId, Object value, CommandSource source,
            String reason) {
        CommandIntent preview = new CommandIntent(pointId, value, CommandAction.WRITE, source, null,
                reason);
        PrepareView prepared = commandService.prepare(projectId, userId, preview);
        if (!prepared.allowed()) {
            String message = prepared.checks().stream()
                    .filter(check -> !check.passed())
                    .map(check -> check.message() == null ? check.name() : check.message())
                    .findFirst()
                    .orElse("控制校验未通过");
            throw new BizException(ControlErrorCode.AUTOMATION_REJECTED, message);
        }
        commandService.execute(projectId, userId, new CommandIntent(pointId, value,
                CommandAction.WRITE, source, prepared.confirmToken(), reason));
    }
}
