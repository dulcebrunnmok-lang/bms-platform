package com.bms.platform.control.domain;

/**
 * 互锁条件（control-safety.md 3）：表达式不满足时给出 message。
 */
public record Interlock(String expression, String message) {
}
