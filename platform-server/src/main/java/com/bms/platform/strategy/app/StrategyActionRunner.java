package com.bms.platform.strategy.app;

import com.bms.platform.strategy.domain.SchedulePlan;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;

/**
 * 场景/日程动作的顺序执行器：负责间隔、失败策略与动作结果明细。
 */
@Service
public class StrategyActionRunner {

    private final SceneCommandGateway commandGateway;

    public StrategyActionRunner(SceneCommandGateway commandGateway) {
        this.commandGateway = commandGateway;
    }

    public Result run(long projectId, long userId, List<SchedulePlan.Action> actions, int intervalS,
            TriggerSource source, String reason, String failureStrategy) {
        List<Map<String, Object>> detail = new ArrayList<>();
        int succeeded = 0;
        int failed = 0;
        String message = null;
        boolean aborted = false;
        boolean stopOnFailure = !"CONTINUE".equalsIgnoreCase(failureStrategy);
        for (int index = 0; index < actions.size(); index += 1) {
            SchedulePlan.Action action = actions.get(index);
            if (index > 0 && intervalS > 0) {
                try {
                    Thread.sleep(intervalS * 1000L);
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    failed += 1;
                    message = "执行被中断";
                    aborted = true;
                    detail.add(row(action.pointId(), "FAILED", message));
                    break;
                }
            }
            try {
                commandGateway.write(projectId, userId, action.pointId(), action.value(), source, reason);
                succeeded += 1;
                detail.add(row(action.pointId(), "SUCCEEDED", null));
            } catch (RuntimeException ex) {
                failed += 1;
                message = ex.getMessage() == null ? "控制下发失败" : ex.getMessage();
                detail.add(row(action.pointId(), "FAILED", message));
                if (stopOnFailure) {
                    aborted = true;
                    break;
                }
            }
        }
        String status = failed == 0 ? "SUCCEEDED"
                : (aborted ? "FAILED" : (succeeded > 0 ? "PARTIAL" : "FAILED"));
        return new Result(actions.size(), succeeded, failed, status, message, detail);
    }

    private static Map<String, Object> row(Long pointId, String status, String message) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("pointId", pointId);
        row.put("status", status);
        if (message != null) {
            row.put("message", message);
        }
        return row;
    }

    public record Result(int total, int succeeded, int failed, String status, String message,
            List<Map<String, Object>> detail) {
    }
}
