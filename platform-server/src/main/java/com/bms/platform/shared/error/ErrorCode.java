package com.bms.platform.shared.error;

import org.springframework.http.HttpStatus;

/**
 * 业务错误码（api-design.md 1.2：格式 {@code {模块缩写}-{三位数字}}）。
 *
 * <p>各业务模块的错误码在模块自己的 {@code api} 包中实现本接口；通用错误码见 {@link CommonErrorCode}。
 */
public interface ErrorCode {

    /** 错误码，如 {@code CTL-004}。 */
    String code();

    /** 对应的 HTTP 状态码。 */
    HttpStatus status();

    /** Problem Details 的 title，面向用户的一句话说明。 */
    String title();
}
