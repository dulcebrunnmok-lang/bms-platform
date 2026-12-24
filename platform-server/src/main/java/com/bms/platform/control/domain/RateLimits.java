package com.bms.platform.control.domain;

/**
 * 限频参数（来自项目控制设置）。
 */
public record RateLimits(int perUserPerMinute, int perProjectPerSecond) {
}
