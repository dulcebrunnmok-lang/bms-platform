package com.bms.platform.iam.infra.security;

import com.bms.platform.shared.error.CommonErrorCode;
import com.bms.platform.shared.error.ErrorCode;
import com.bms.platform.shared.error.Problems;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;

/**
 * 安全过滤器链中的错误响应：与 MVC 层一致，输出 RFC 9457 Problem Details（api-design.md 1.2）。
 */
final class SecurityProblems {

    private SecurityProblems() {
    }

    static void write(HttpServletResponse response, ObjectMapper objectMapper, ErrorCode errorCode, String detail)
            throws IOException {
        ProblemDetail problem = Problems.of(errorCode, detail);
        response.setStatus(errorCode.status().value());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        objectMapper.writeValue(response.getOutputStream(), problem);
    }

    static void unauthorized(HttpServletResponse response, ObjectMapper objectMapper) throws IOException {
        write(response, objectMapper, CommonErrorCode.UNAUTHORIZED, "未认证或登录已失效");
    }

    static void forbidden(HttpServletResponse response, ObjectMapper objectMapper) throws IOException {
        write(response, objectMapper, CommonErrorCode.FORBIDDEN, "没有访问权限");
    }
}
