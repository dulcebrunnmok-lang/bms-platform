package com.bms.platform.iam.web.dto;

/**
 * Access Token 响应；Refresh Token 通过 HttpOnly Cookie 返回，不出现在响应体。
 */
public record TokenResponse(String accessToken, long expiresIn) {
}
