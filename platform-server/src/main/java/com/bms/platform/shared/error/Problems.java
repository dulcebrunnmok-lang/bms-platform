package com.bms.platform.shared.error;

import com.bms.platform.shared.web.TraceId;
import java.net.URI;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;

/**
 * 构造 RFC 9457 Problem Details（api-design.md 1.2），保证所有错误响应结构一致。
 */
public final class Problems {

    private static final URI ABOUT_BLANK = URI.create("about:blank");

    private Problems() {
    }

    public static ProblemDetail of(ErrorCode errorCode, String detail) {
        return of(errorCode.status(), errorCode.code(), errorCode.title(), detail, List.of());
    }

    public static ProblemDetail of(ErrorCode errorCode, String detail, List<FieldErrorDetail> errors) {
        return of(errorCode.status(), errorCode.code(), errorCode.title(), detail, errors);
    }

    public static ProblemDetail of(HttpStatus status, String code, String title, String detail,
            List<FieldErrorDetail> errors) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setType(ABOUT_BLANK);
        problem.setTitle(title);
        problem.setProperty("code", code);
        String traceId = TraceId.current();
        if (traceId != null) {
            problem.setProperty("traceId", traceId);
        }
        if (errors != null && !errors.isEmpty()) {
            problem.setProperty("errors", errors);
        }
        return problem;
    }
}
