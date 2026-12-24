package com.bms.platform.shared.tenant;

import com.bms.platform.shared.error.BizException;
import com.bms.platform.shared.error.CommonErrorCode;
import java.util.Optional;

/**
 * 多租户上下文：当前请求的项目（以及用户）标识，供 MyBatis-Plus 多租户插件使用。
 *
 * <p>项目上下文来自请求头 {@code X-Project-Id}（api-design.md 1.1），由
 * {@code TenantContextFilter} 写入、请求结束时清理；测试或后台任务可直接设置。
 *
 * <p>缺少项目上下文时 {@link #requireProjectId()} 会抛错，绝不允许退化为跨项目查询。
 */
public final class TenantContext {

    /**
     * 当前租户。
     *
     * @param projectId 项目 ID
     * @param userId    当前用户 ID（登录后由 IAM 写入；未登录或系统任务为 null）
     */
    public record Tenant(long projectId, Long userId) {
    }

    private static final ThreadLocal<Tenant> CURRENT = new ThreadLocal<>();

    private TenantContext() {
    }

    public static void set(long projectId, Long userId) {
        CURRENT.set(new Tenant(projectId, userId));
    }

    public static void setProjectId(long projectId) {
        Tenant tenant = CURRENT.get();
        CURRENT.set(new Tenant(projectId, tenant == null ? null : tenant.userId()));
    }

    public static void setUserId(Long userId) {
        Tenant tenant = CURRENT.get();
        if (tenant == null) {
            throw new IllegalStateException("尚未设置项目上下文，不能单独设置 userId");
        }
        CURRENT.set(new Tenant(tenant.projectId(), userId));
    }

    public static Optional<Tenant> current() {
        return Optional.ofNullable(CURRENT.get());
    }

    public static Optional<Long> projectId() {
        Tenant tenant = CURRENT.get();
        return tenant == null ? Optional.empty() : Optional.of(tenant.projectId());
    }

    /**
     * 取当前项目 ID；缺失时抛 400（请求头 X-Project-Id 缺失或非法）。
     */
    public static long requireProjectId() {
        Tenant tenant = CURRENT.get();
        if (tenant == null) {
            throw new BizException(CommonErrorCode.VALIDATION_FAILED,
                    "缺少项目上下文：请求头 X-Project-Id 缺失");
        }
        return tenant.projectId();
    }

    public static void clear() {
        CURRENT.remove();
    }

    /**
     * 在指定项目上下文中执行，结束后恢复原有上下文。
     */
    public static Scope useProject(long projectId) {
        Tenant previous = CURRENT.get();
        setProjectId(projectId);
        return new Scope(previous);
    }

    /** 上下文作用域，配合 try-with-resources 使用。 */
    public static final class Scope implements AutoCloseable {

        private final Tenant previous;

        private Scope(Tenant previous) {
            this.previous = previous;
        }

        @Override
        public void close() {
            if (previous == null) {
                CURRENT.remove();
            } else {
                CURRENT.set(previous);
            }
        }
    }
}
