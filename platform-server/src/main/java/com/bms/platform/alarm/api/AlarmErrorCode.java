package com.bms.platform.alarm.api;

import com.bms.platform.shared.error.ErrorCode;
import org.springframework.http.HttpStatus;

/**
 * 告警模块错误码（api-design.md 1.2：模块缩写 ALM）。
 */
public enum AlarmErrorCode implements ErrorCode {

    RULE_NOT_FOUND("ALM-001", HttpStatus.NOT_FOUND, "告警规则不存在"),
    ALARM_NOT_FOUND("ALM-002", HttpStatus.NOT_FOUND, "告警事件不存在"),
    RULE_INVALID("ALM-003", HttpStatus.UNPROCESSABLE_ENTITY, "告警规则参数不合法"),
    SHELF_INVALID("ALM-004", HttpStatus.UNPROCESSABLE_ENTITY, "告警屏蔽参数不合法"),
    SHELF_NOT_FOUND("ALM-005", HttpStatus.NOT_FOUND, "告警屏蔽不存在"),
    ALARM_ALREADY_CLOSED("ALM-006", HttpStatus.UNPROCESSABLE_ENTITY, "告警已关闭，不能重复处理"),
    VERSION_CONFLICT("ALM-007", HttpStatus.CONFLICT, "数据已被他人修改，请刷新后重试"),
    NOTIFY_INVALID("ALM-008", HttpStatus.UNPROCESSABLE_ENTITY, "通知策略参数不合法"),
    POLICY_NOT_FOUND("ALM-009", HttpStatus.NOT_FOUND, "通知策略不存在");

    private final String code;
    private final HttpStatus status;
    private final String title;

    AlarmErrorCode(String code, HttpStatus status, String title) {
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
}
