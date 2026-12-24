package com.bms.platform.shared.error;

import org.springframework.http.HttpStatus;

/**
 * 与业务模块无关的通用错误码。
 *
 * <p>api-design.md 1.2 只规定了业务模块缩写（IAM、AST、CTL…），未定义通用前缀。
 * 这里统一使用 {@code SYS} 前缀表示平台通用错误，模块错误码仍由各模块 api 包定义。
 */
public enum CommonErrorCode implements ErrorCode {

    VALIDATION_FAILED("SYS-400", HttpStatus.BAD_REQUEST, "请求参数不合法"),
    UNAUTHORIZED("SYS-401", HttpStatus.UNAUTHORIZED, "未认证或登录已失效"),
    FORBIDDEN("SYS-403", HttpStatus.FORBIDDEN, "没有访问权限"),
    NOT_FOUND("SYS-404", HttpStatus.NOT_FOUND, "资源不存在"),
    CONFLICT("SYS-409", HttpStatus.CONFLICT, "请求冲突"),
    BUSINESS_RULE_VIOLATED("SYS-422", HttpStatus.UNPROCESSABLE_ENTITY, "业务校验失败"),
    RATE_LIMITED("SYS-429", HttpStatus.TOO_MANY_REQUESTS, "请求过于频繁"),
    INTERNAL_ERROR("SYS-500", HttpStatus.INTERNAL_SERVER_ERROR, "服务内部错误");

    private final String code;
    private final HttpStatus status;
    private final String title;

    CommonErrorCode(String code, HttpStatus status, String title) {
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
