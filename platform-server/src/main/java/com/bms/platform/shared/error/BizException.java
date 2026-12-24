package com.bms.platform.shared.error;

import java.util.List;

/**
 * 业务异常：由全局异常处理器转换为 RFC 9457 Problem Details（api-design.md 1.2）。
 *
 * <p>业务校验失败时抛出本异常（dev-conventions.md 3.1），不要直接返回错误结构。
 */
public class BizException extends RuntimeException {

    private final ErrorCode errorCode;
    private final List<FieldErrorDetail> errors;

    public BizException(ErrorCode errorCode, String detail) {
        this(errorCode, detail, List.of());
    }

    public BizException(ErrorCode errorCode, String detail, List<FieldErrorDetail> errors) {
        super(detail);
        this.errorCode = errorCode;
        this.errors = List.copyOf(errors);
    }

    public ErrorCode errorCode() {
        return errorCode;
    }

    public List<FieldErrorDetail> errors() {
        return errors;
    }

    /** 资源不存在，或资源属于其他项目（api-design.md 1.2：不暴露资源是否存在）。 */
    public static BizException notFound(String detail) {
        return new BizException(CommonErrorCode.NOT_FOUND, detail);
    }

    /** 业务规则校验失败（对应 HTTP 422）。 */
    public static BizException unprocessable(String detail) {
        return new BizException(CommonErrorCode.BUSINESS_RULE_VIOLATED, detail);
    }

    /** 参数不合法（对应 HTTP 400）。 */
    public static BizException invalidArgument(String detail) {
        return new BizException(CommonErrorCode.VALIDATION_FAILED, detail);
    }

    /** 参数不合法，并携带字段级错误。 */
    public static BizException invalidArgument(String detail, List<FieldErrorDetail> errors) {
        return new BizException(CommonErrorCode.VALIDATION_FAILED, detail, errors);
    }

    /** 冲突：乐观锁、编码重复、状态不允许（对应 HTTP 409）。 */
    public static BizException conflict(String detail) {
        return new BizException(CommonErrorCode.CONFLICT, detail);
    }
}
