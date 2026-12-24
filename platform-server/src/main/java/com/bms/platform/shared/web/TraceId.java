package com.bms.platform.shared.web;

import java.util.concurrent.ThreadLocalRandom;
import java.util.regex.Pattern;
import org.slf4j.MDC;

/**
 * traceId 工具：写入 MDC 供 JSON 日志携带，同时通过响应头回传给调用方。
 *
 * <p>业务代码不要直接读写 MDC，统一使用本类，避免键名不一致。
 */
public final class TraceId {

    /** MDC 中的键名，与 logback 配置的 {@code includeMdc} 对应。 */
    public static final String MDC_KEY = "traceId";

    /** 请求 / 响应头名称。 */
    public static final String HEADER = "X-Trace-Id";

    private static final Pattern VALID_TRACE_ID = Pattern.compile("[0-9a-fA-F]{8,32}");

    private TraceId() {
    }

    /** 当前线程的 traceId；不在请求线程内时返回 null。 */
    public static String current() {
        return MDC.get(MDC_KEY);
    }

    /** 合法（8~32 位十六进制）的上游 traceId 直接复用，否则返回 null。 */
    static String acceptFromUpstream(String candidate) {
        if (candidate == null) {
            return null;
        }
        String trimmed = candidate.trim();
        return VALID_TRACE_ID.matcher(trimmed).matches() ? trimmed : null;
    }

    /** 生成 16 位十六进制 traceId。 */
    static String generate() {
        long value = ThreadLocalRandom.current().nextLong();
        return String.format("%016x", value);
    }
}
