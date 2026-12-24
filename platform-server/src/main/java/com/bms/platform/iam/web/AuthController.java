package com.bms.platform.iam.web;

import com.bms.platform.iam.app.AuthService;
import com.bms.platform.iam.web.dto.LoginRequest;
import com.bms.platform.iam.web.dto.TokenResponse;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 认证接口（api-design.md 第 2 节）：登录、刷新、登出。
 *
 * <p>Refresh Token 只放在 HttpOnly、Secure、SameSite=Strict 的 Cookie 中，响应体只返回 Access Token。
 */
@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private static final String REFRESH_COOKIE = "${bms.iam.refresh-token.cookie-name:refresh_token}";

    private final AuthService authService;

    private final String cookieName;

    private final String cookiePath;

    public AuthController(AuthService authService,
            @Value("${bms.iam.refresh-token.cookie-name:refresh_token}") String cookieName,
            @Value("${bms.iam.refresh-token.cookie-path:/api/v1/auth}") String cookiePath) {
        this.authService = authService;
        this.cookieName = cookieName;
        this.cookiePath = cookiePath;
    }

    @PostMapping("/login")
    public ResponseEntity<TokenResponse> login(@Valid @RequestBody LoginRequest request, HttpServletResponse response) {
        AuthService.LoginResult result = authService.login(request.username(), request.password());
        response.addHeader(HttpHeaders.SET_COOKIE, refreshCookie(result).toString());
        return ResponseEntity.ok(new TokenResponse(result.accessToken(), result.expiresIn()));
    }

    @PostMapping("/refresh")
    public ResponseEntity<TokenResponse> refresh(
            @CookieValue(name = REFRESH_COOKIE, required = false) String refreshToken,
            HttpServletResponse response) {
        AuthService.LoginResult result = authService.refresh(refreshToken);
        response.addHeader(HttpHeaders.SET_COOKIE, refreshCookie(result).toString());
        return ResponseEntity.ok(new TokenResponse(result.accessToken(), result.expiresIn()));
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(@CookieValue(name = REFRESH_COOKIE, required = false) String refreshToken,
            HttpServletResponse response) {
        authService.logout(refreshToken);
        response.addHeader(HttpHeaders.SET_COOKIE, clearCookie().toString());
        return ResponseEntity.noContent().build();
    }

    private ResponseCookie refreshCookie(AuthService.LoginResult result) {
        return ResponseCookie.from(cookieName, result.refreshToken())
                .httpOnly(true)
                .secure(true)
                .sameSite("Strict")
                .path(cookiePath)
                .maxAge(result.refreshTokenTtl())
                .build();
    }

    private ResponseCookie clearCookie() {
        return ResponseCookie.from(cookieName, "")
                .httpOnly(true)
                .secure(true)
                .sameSite("Strict")
                .path(cookiePath)
                .maxAge(0)
                .build();
    }
}
