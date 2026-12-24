package com.bms.platform.shared.error;

/**
 * Problem Details 中的字段级错误（api-design.md 1.2 的 {@code errors} 数组）。
 *
 * @param field   字段路径，如 {@code value} 或 {@code items[3].pointId}
 * @param message 面向用户的错误说明
 */
public record FieldErrorDetail(String field, String message) {
}
