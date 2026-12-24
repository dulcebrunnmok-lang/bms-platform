package com.bms.platform.iam.web.dto;

/**
 * 数据权限响应体（projectId、spaceId 以字符串传输）。
 */
public record DataScopeResponse(String projectId, String spaceId) {
}
