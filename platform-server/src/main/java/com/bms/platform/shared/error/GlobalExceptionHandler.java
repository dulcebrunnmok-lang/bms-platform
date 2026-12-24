package com.bms.platform.shared.error;

import jakarta.validation.ConstraintViolationException;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/**
 * 全局异常处理：把异常统一转换为 RFC 9457 Problem Details（api-design.md 1.2）。
 *
 * <p>响应体的 {@code traceId} 取自 MDC（由 {@code TraceIdFilter} 写入），便于与日志关联。
 */
@RestControllerAdvice
@Order(Ordered.LOWEST_PRECEDENCE)
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(BizException.class)
    public ResponseEntity<ProblemDetail> handleBizException(BizException ex) {
        ErrorCode errorCode = ex.errorCode();
        log.warn("业务异常 code={} detail={}", errorCode.code(), ex.getMessage());
        return respond(errorCode, ex.getMessage(), ex.errors());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ProblemDetail> handleMethodArgumentNotValid(MethodArgumentNotValidException ex) {
        List<FieldErrorDetail> errors = ex.getBindingResult().getFieldErrors().stream()
                .map(GlobalExceptionHandler::toFieldErrorDetail)
                .toList();
        return respond(CommonErrorCode.VALIDATION_FAILED, "请求参数校验失败", errors);
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ProblemDetail> handleConstraintViolation(ConstraintViolationException ex) {
        List<FieldErrorDetail> errors = ex.getConstraintViolations().stream()
                .map(violation -> new FieldErrorDetail(
                        violation.getPropertyPath().toString(), violation.getMessage()))
                .toList();
        return respond(CommonErrorCode.VALIDATION_FAILED, "请求参数校验失败", errors);
    }

    @ExceptionHandler({
            HttpMessageNotReadableException.class,
            MethodArgumentTypeMismatchException.class,
            MissingServletRequestParameterException.class
    })
    public ResponseEntity<ProblemDetail> handleBadRequest(Exception ex) {
        return respond(CommonErrorCode.VALIDATION_FAILED, "请求参数格式错误", List.of());
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ProblemDetail> handleUnexpected(Exception ex) {
        log.error("未处理的异常", ex);
        return respond(CommonErrorCode.INTERNAL_ERROR, "服务内部错误，请联系管理员", List.of());
    }

    private static FieldErrorDetail toFieldErrorDetail(FieldError fieldError) {
        String message = Optional.ofNullable(fieldError.getDefaultMessage()).orElse("参数不合法");
        return new FieldErrorDetail(fieldError.getField(), message);
    }

    private static ResponseEntity<ProblemDetail> respond(ErrorCode errorCode, String detail,
            List<FieldErrorDetail> errors) {
        HttpStatus status = errorCode.status();
        ProblemDetail problem = Problems.of(errorCode, detail, errors);
        return ResponseEntity.status(status)
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(problem);
    }
}
