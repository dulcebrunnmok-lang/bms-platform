package com.bms.platform.iam.app.audit;

import com.bms.platform.iam.app.AuditRecorder;
import java.util.LinkedHashMap;
import java.util.Map;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * 审计切面：写操作成功后追加一条审计日志。
 *
 * <p>只记录请求方法与路径，不序列化入参，避免密码等敏感字段进入审计明细（dev-conventions 3.4）。
 */
@Aspect
@Component
public class AuditAspect {

    private static final Logger log = LoggerFactory.getLogger(AuditAspect.class);

    private final AuditRecorder auditRecorder;

    public AuditAspect(AuditRecorder auditRecorder) {
        this.auditRecorder = auditRecorder;
    }

    @Around("@annotation(audited)")
    public Object around(ProceedingJoinPoint joinPoint, Audited audited) throws Throwable {
        Object result = joinPoint.proceed();
        try {
            Map<String, Object> detail = new LinkedHashMap<>();
            String target = "method=" + joinPoint.getSignature().getName();
            if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes) {
                detail.put("method", attributes.getRequest().getMethod());
                detail.put("path", attributes.getRequest().getRequestURI());
                target = attributes.getRequest().getMethod() + " " + attributes.getRequest().getRequestURI();
            }
            auditRecorder.record(audited.action(), target, detail);
        } catch (RuntimeException ex) {
            // 审计失败不影响业务结果
            log.warn("审计日志写入失败 action={}", audited.action(), ex);
        }
        return result;
    }
}
