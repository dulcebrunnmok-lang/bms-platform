package com.bms.platform.control.app;

/**
 * 指令频率限制的判定结果。
 */
public record RateLimitDecision(boolean allowed, String message) {

    public static RateLimitDecision allow() {
        return new RateLimitDecision(true, null);
    }

    public static RateLimitDecision deny(String message) {
        return new RateLimitDecision(false, message);
    }
}
