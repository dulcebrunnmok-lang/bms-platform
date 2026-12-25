package com.bms.platform.ai.api;

import com.bms.platform.shared.error.ErrorCode;
import org.springframework.http.HttpStatus;

/** AI 错误码。 */
public enum AiErrorCode implements ErrorCode {

    ANOMALY_NOT_FOUND("AI-001", HttpStatus.NOT_FOUND, "异常记录不存在"),
    FEEDBACK_INVALID("AI-002", HttpStatus.UNPROCESSABLE_ENTITY, "反馈值不合法");

    private final String code;

    private final HttpStatus status;

    private final String title;

    AiErrorCode(String code, HttpStatus status, String title) {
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
