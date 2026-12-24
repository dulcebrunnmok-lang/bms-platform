package com.bms.platform.iam.app.audit;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 标记需要审计的写操作（api-design.md：审计日志由 AOP 记录所有写操作）。
 *
 * <p>只记录“成功完成”的操作；认证失败等特殊场景由应用服务显式写入。
 */
@Documented
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface Audited {

    /** 审计动作，形如 {@code iam:user:create}。 */
    String action();
}
