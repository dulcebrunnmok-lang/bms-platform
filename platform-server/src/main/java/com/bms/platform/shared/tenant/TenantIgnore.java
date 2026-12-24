package com.bms.platform.shared.tenant;

import java.util.function.Supplier;

/**
 * 多租户过滤的显式豁免（dev-conventions.md 3.2）。
 *
 * <p>只有系统级任务（如跨项目统计、定时扫描）才需要关闭自动附加的 {@code project_id} 条件，
 * 调用处必须写明理由，禁止在 web/app 层的普通请求处理中使用。
 */
public final class TenantIgnore {

    private static final ThreadLocal<Integer> DEPTH = ThreadLocal.withInitial(() -> 0);

    private TenantIgnore() {
    }

    /** 是否处于豁免范围内。 */
    public static boolean isActive() {
        return DEPTH.get() > 0;
    }

    public static <T> T call(Supplier<T> action) {
        enter();
        try {
            return action.get();
        } finally {
            exit();
        }
    }

    public static void run(Runnable action) {
        enter();
        try {
            action.run();
        } finally {
            exit();
        }
    }

    private static void enter() {
        DEPTH.set(DEPTH.get() + 1);
    }

    private static void exit() {
        int depth = DEPTH.get() - 1;
        if (depth <= 0) {
            DEPTH.remove();
        } else {
            DEPTH.set(depth);
        }
    }
}
