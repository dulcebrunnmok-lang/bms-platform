package com.bms.platform.iam.api;

/**
 * 数据权限条目：项目 + 空间子树（api-design.md 第 2 节）。
 *
 * <p>{@code spaceId} 为空表示整个项目可选；否则只允许该空间及其子树。
 */
public record DataScope(long projectId, Long spaceId) {
}
