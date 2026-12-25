package com.bms.platform.strategy.api;

import com.bms.platform.shared.error.ErrorCode;
import org.springframework.http.HttpStatus;

/**
 * 策略联动错误码（模块缩写 STR）。
 */
public enum StrategyErrorCode implements ErrorCode {

    CALENDAR_NOT_FOUND("STR-001", HttpStatus.NOT_FOUND, "节假日日历不存在"),
    CALENDAR_INVALID("STR-002", HttpStatus.UNPROCESSABLE_ENTITY, "节假日日历配置不合法"),
    CALENDAR_IN_USE("STR-003", HttpStatus.UNPROCESSABLE_ENTITY, "节假日日历已被日程引用，不能删除"),
    SCHEDULE_NOT_FOUND("STR-004", HttpStatus.NOT_FOUND, "日程不存在"),
    SCHEDULE_INVALID("STR-005", HttpStatus.UNPROCESSABLE_ENTITY, "日程配置不合法"),
    SCENE_NOT_FOUND("STR-006", HttpStatus.NOT_FOUND, "场景不存在"),
    SCENE_INVALID("STR-007", HttpStatus.UNPROCESSABLE_ENTITY, "场景配置不合法"),
    CREATOR_DISABLED("STR-008", HttpStatus.UNPROCESSABLE_ENTITY, "创建人已不在项目内，策略已自动停用"),
    EXECUTION_REJECTED("STR-009", HttpStatus.UNPROCESSABLE_ENTITY, "场景执行被控制服务拒绝"),
    EXECUTION_NOT_FOUND("STR-010", HttpStatus.NOT_FOUND, "执行记录不存在");

    private final String code;

    private final HttpStatus status;

    private final String title;

    StrategyErrorCode(String code, HttpStatus status, String title) {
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
