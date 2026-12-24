package com.bms.platform.iam.app;

import com.bms.platform.iam.api.AuditTrail;
import com.bms.platform.iam.infra.entity.AuditLogEntity;
import com.bms.platform.iam.infra.mapper.AuditLogMapper;
import com.bms.platform.iam.infra.security.CurrentActor;
import com.bms.platform.shared.id.SnowflakeIdGenerator;
import com.bms.platform.shared.tenant.TenantContext;
import com.bms.platform.shared.web.TraceId;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * 审计日志写入（只增不改）。
 *
 * <p>使用 REQUIRES_NEW：业务事务回滚时，审计记录（例如登录失败）仍然保留。
 */
@Service
public class AuditRecorder implements AuditTrail {

    private static final Logger log = LoggerFactory.getLogger(AuditRecorder.class);

    private final AuditLogMapper auditLogMapper;

    private final SnowflakeIdGenerator idGenerator;

    private final ObjectMapper objectMapper;

    public AuditRecorder(AuditLogMapper auditLogMapper, SnowflakeIdGenerator idGenerator, ObjectMapper objectMapper) {
        this.auditLogMapper = auditLogMapper;
        this.idGenerator = idGenerator;
        this.objectMapper = objectMapper;
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(String action, String target, Map<String, Object> detail) {
        AuditLogEntity entity = new AuditLogEntity();
        entity.setId(idGenerator.nextId());
        entity.setProjectId(TenantContext.projectId().orElse(null));
        entity.setActorId(CurrentActor.id().isPresent() ? CurrentActor.id().getAsLong() : null);
        entity.setAction(action);
        entity.setTarget(target);
        entity.setDetail(toJson(detail));
        entity.setIp(clientIp());
        entity.setTraceId(TraceId.current());
        entity.setAt(OffsetDateTime.now(ZoneOffset.UTC));
        auditLogMapper.insert(entity);
    }

    /** 记录认证类事件（登录失败没有项目上下文与登录用户）。 */
    public void recordAuthEvent(String action, String username, Map<String, Object> extra) {
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("username", username);
        if (extra != null) {
            detail.putAll(extra);
        }
        try {
            record(action, "auth", detail);
        } catch (RuntimeException ex) {
            // 审计失败不能影响认证流程
            log.warn("审计日志写入失败 action={}", action, ex);
        }
    }

    private String toJson(Map<String, Object> detail) {
        if (detail == null || detail.isEmpty()) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(detail);
        } catch (JsonProcessingException ex) {
            log.warn("审计明细序列化失败", ex);
            return null;
        }
    }

    private static String clientIp() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes) {
            return attributes.getRequest().getRemoteAddr();
        }
        return null;
    }
}
