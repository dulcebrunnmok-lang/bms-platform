package com.bms.platform.iam.api;

import java.util.Map;

/**
 * 审计日志写入（其他模块不能引用 {@code iam.app}，因此把写审计的能力放到 api 包）。
 *
 * <p>实现方使用独立事务：业务回滚时审计记录仍然保留（例如控制总开关关闭操作）。
 */
public interface AuditTrail {

    /**
     * 追加一条审计日志。
     *
     * @param action 审计动作，形如 {@code ctl:setting:update}
     * @param target 操作对象，形如 {@code PUT /api/v1/control/settings}
     * @param detail 明细（不要放密码、Token 等敏感信息）
     */
    void record(String action, String target, Map<String, Object> detail);
}
