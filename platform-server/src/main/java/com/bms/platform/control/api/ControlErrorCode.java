package com.bms.platform.control.api;

import com.bms.platform.shared.error.ErrorCode;
import org.springframework.http.HttpStatus;

/**
 * 控制模块错误码（control-safety.md 第 4 节；api-design.md 1.2：{@code CTL-{三位数字}}）。
 */
public enum ControlErrorCode implements ErrorCode {

    CONTROL_DISABLED("CTL-001", HttpStatus.UNPROCESSABLE_ENTITY, "项目控制总开关已关闭"),
    POINT_NOT_WRITABLE("CTL-002", HttpStatus.UNPROCESSABLE_ENTITY, "点位不存在、已停用或未开启可写"),
    SOURCE_NOT_ALLOWED("CTL-003", HttpStatus.UNPROCESSABLE_ENTITY, "该点位不允许此指令来源"),
    COMMAND_FORBIDDEN("CTL-004", HttpStatus.FORBIDDEN, "没有控制该点位的权限"),
    EQUIPMENT_LOCKED("CTL-005", HttpStatus.UNPROCESSABLE_ENTITY, "设备处于检修锁定状态"),
    VALUE_INVALID("CTL-006", HttpStatus.UNPROCESSABLE_ENTITY, "目标值不合法"),
    GATEWAY_NOT_READY("CTL-007", HttpStatus.UNPROCESSABLE_ENTITY, "所属网关离线或配置未生效"),
    INTERLOCK_UNSATISFIED("CTL-008", HttpStatus.UNPROCESSABLE_ENTITY, "互锁条件不满足"),
    RATE_LIMITED("CTL-009", HttpStatus.TOO_MANY_REQUESTS, "控制指令过于频繁"),
    POINT_BUSY("CTL-010", HttpStatus.CONFLICT, "同一点位有正在执行的指令"),
    CONFIRM_INVALID("CTL-011", HttpStatus.UNPROCESSABLE_ENTITY, "二次确认无效或已过期"),
    REDIS_UNAVAILABLE("CTL-012", HttpStatus.SERVICE_UNAVAILABLE, "控制功能暂不可用：实时依赖不可达"),
    PUBLISH_FAILED("CTL-013", HttpStatus.SERVICE_UNAVAILABLE, "控制指令下发失败"),
    COMMAND_NOT_FOUND("CTL-014", HttpStatus.NOT_FOUND, "控制指令不存在"),
    AUTOMATION_REJECTED("CTL-015", HttpStatus.UNPROCESSABLE_ENTITY, "自动化控制校验未通过");

    private final String code;
    private final HttpStatus status;
    private final String title;

    ControlErrorCode(String code, HttpStatus status, String title) {
        this.code = code;
        this.status = status;
        this.title = title;
    }

    @Override
    public String code() {
        return code;
    }

    @Override
    public HttpStatus status() {
        return status;
    }

    @Override
    public String title() {
        return title;
    }

    /** 按三位编号查找（校验流水线用字符串记录错误码）。 */
    public static ControlErrorCode byCode(String code) {
        for (ControlErrorCode candidate : values()) {
            if (candidate.code.equals(code)) {
                return candidate;
            }
        }
        throw new IllegalArgumentException("未知的控制错误码：" + code);
    }
}
