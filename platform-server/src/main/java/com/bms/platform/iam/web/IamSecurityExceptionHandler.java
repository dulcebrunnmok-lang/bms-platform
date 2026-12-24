package com.bms.platform.iam.web;

import com.bms.platform.shared.error.CommonErrorCode;
import com.bms.platform.shared.error.Problems;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * 方法级权限（{@code @PreAuthorize}）被拒绝时的响应。
 *
 * <p>该异常发生在 Controller 调用内部，安全过滤器链的 AccessDeniedHandler 处理不到，
 * 必须由 MVC 异常处理转换为 403 Problem Details；优先级高于 {@code GlobalExceptionHandler}
 * 的兜底 500 处理。
 */
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
public class IamSecurityExceptionHandler {

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ProblemDetail> handleAccessDenied(AccessDeniedException ex) {
        ProblemDetail problem = Problems.of(CommonErrorCode.FORBIDDEN, "没有访问权限");
        return ResponseEntity.status(CommonErrorCode.FORBIDDEN.status())
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(problem);
    }
}
