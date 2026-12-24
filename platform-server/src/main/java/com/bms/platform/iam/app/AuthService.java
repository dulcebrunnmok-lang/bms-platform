package com.bms.platform.iam.app;

import com.bms.platform.iam.api.IamErrorCode;
import com.bms.platform.iam.domain.login.LoginLockPolicy;
import com.bms.platform.iam.infra.entity.AuthSessionEntity;
import com.bms.platform.iam.infra.entity.UserEntity;
import com.bms.platform.iam.infra.mapper.AuthSessionMapper;
import com.bms.platform.iam.infra.mapper.RolePermissionMapper;
import com.bms.platform.iam.infra.mapper.UserMapper;
import com.bms.platform.iam.infra.security.IamProperties;
import com.bms.platform.iam.infra.security.JwtTokenService;
import com.bms.platform.shared.error.BizException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

/**
 * 登录、刷新、登出（api-design.md 第 2 节）。
 *
 * <p>Refresh Token 每次刷新都会更换：旧会话记录 {@code used_at}，再次出现即视为泄露，
 * 吊销该用户的全部会话（Token 重用检测）。
 *
 * <p>登录失败计数与锁定状态必须落库，因此本类的方法**不开事务**，避免抛错时回滚失败计数。
 */
@Service
public class AuthService {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    /** 登录成功的结果：Access Token 返回给前端，Refresh Token 写入 Cookie。 */
    public record LoginResult(String accessToken, long expiresIn, String refreshToken, Duration refreshTokenTtl) {
    }

    private final UserMapper userMapper;

    private final AuthSessionMapper sessionMapper;

    private final RolePermissionMapper rolePermissionMapper;

    private final PasswordEncoder passwordEncoder;

    private final JwtTokenService jwtTokenService;

    private final IamProperties properties;

    private final AuditRecorder auditRecorder;

    public AuthService(UserMapper userMapper, AuthSessionMapper sessionMapper,
            RolePermissionMapper rolePermissionMapper, PasswordEncoder passwordEncoder,
            JwtTokenService jwtTokenService, IamProperties properties, AuditRecorder auditRecorder) {
        this.userMapper = userMapper;
        this.sessionMapper = sessionMapper;
        this.rolePermissionMapper = rolePermissionMapper;
        this.passwordEncoder = passwordEncoder;
        this.jwtTokenService = jwtTokenService;
        this.properties = properties;
        this.auditRecorder = auditRecorder;
    }

    public LoginResult login(String username, String rawPassword) {
        Instant now = Instant.now();
        UserEntity user = userMapper.selectByUsername(username);
        if (user == null) {
            auditRecorder.recordAuthEvent("auth:login-failed", username, Map.of("reason", "USER_NOT_FOUND"));
            throw new BizException(IamErrorCode.INVALID_CREDENTIALS, "用户名或密码错误");
        }
        if (!Boolean.TRUE.equals(user.getEnabled())) {
            throw new BizException(IamErrorCode.ACCOUNT_DISABLED, "账号已停用");
        }
        LoginLockPolicy.State state = LoginLockPolicy.effectiveAt(
                new LoginLockPolicy.State(user.getFailedLoginCount() == null ? 0 : user.getFailedLoginCount(),
                        toInstant(user.getLockedUntil())), now);
        if (state.lockedAt(now)) {
            throw lockedException();
        }
        if (rawPassword == null || !passwordEncoder.matches(rawPassword, user.getPasswordHash())) {
            LoginLockPolicy.State next = LoginLockPolicy.onFailure(state, now,
                    properties.getLogin().getMaxFailures(), properties.getLogin().getLockDuration());
            userMapper.updateLoginFailure(user.getId(), next.failedCount(), toOffsetDateTime(next.lockedUntil()),
                    toOffsetDateTime(now));
            auditRecorder.recordAuthEvent("auth:login-failed", username, Map.of("reason", "BAD_PASSWORD"));
            if (next.lockedAt(now)) {
                throw lockedException();
            }
            throw new BizException(IamErrorCode.INVALID_CREDENTIALS, "用户名或密码错误");
        }

        userMapper.updateLoginSuccess(user.getId(), toOffsetDateTime(now));
        String refreshToken = newSession(user.getId(), now);
        return issueTokens(user, refreshToken);
    }

    public LoginResult refresh(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            throw new BizException(IamErrorCode.INVALID_REFRESH_TOKEN, "缺少 Refresh Token");
        }
        Instant now = Instant.now();
        String tokenHash = sha256(rawToken);
        AuthSessionEntity session = sessionMapper.selectByTokenHash(tokenHash);
        if (session == null) {
            throw new BizException(IamErrorCode.INVALID_REFRESH_TOKEN, "Refresh Token 无效");
        }
        if (session.getUsedAt() != null || session.getRevokedAt() != null) {
            // Token 重用：视为泄露，吊销该用户全部会话
            sessionMapper.revokeAllForUser(session.getUserId(), toOffsetDateTime(now), "TOKEN_REUSE");
            auditRecorder.recordAuthEvent("auth:refresh-reuse", "userId=" + session.getUserId(),
                    Map.of("sessionId", session.getId()));
            throw new BizException(IamErrorCode.INVALID_REFRESH_TOKEN, "Refresh Token 已被使用，全部会话已吊销");
        }
        if (session.getExpiresAt() == null || !session.getExpiresAt().toInstant().isAfter(now)) {
            sessionMapper.revokeByTokenHash(tokenHash, toOffsetDateTime(now), "EXPIRED");
            throw new BizException(IamErrorCode.INVALID_REFRESH_TOKEN, "Refresh Token 已过期，请重新登录");
        }
        UserEntity user = userMapper.selectById(session.getUserId());
        if (user == null || !Boolean.TRUE.equals(user.getEnabled())) {
            sessionMapper.revokeAllForUser(session.getUserId(), toOffsetDateTime(now), "ACCOUNT_DISABLED");
            throw new BizException(IamErrorCode.INVALID_REFRESH_TOKEN, "账号不可用，请重新登录");
        }

        String newToken = randomToken();
        String newTokenHash = sha256(newToken);
        int updated = sessionMapper.markUsed(tokenHash, toOffsetDateTime(now), newTokenHash);
        if (updated == 0) {
            // 并发刷新：另一个请求已经用掉了这个 Token，按重用处理
            sessionMapper.revokeAllForUser(session.getUserId(), toOffsetDateTime(now), "TOKEN_REUSE");
            throw new BizException(IamErrorCode.INVALID_REFRESH_TOKEN, "Refresh Token 已被使用，全部会话已吊销");
        }
        AuthSessionEntity next = new AuthSessionEntity();
        next.setUserId(session.getUserId());
        next.setTokenHash(newTokenHash);
        next.setIssuedAt(toOffsetDateTime(now));
        next.setExpiresAt(toOffsetDateTime(now.plus(properties.getRefreshToken().getTtl())));
        sessionMapper.insert(next);
        return issueTokens(user, newToken);
    }

    /** 登出：吊销当前会话（幂等，Token 缺失或已吊销都返回成功）。 */
    public void logout(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            return;
        }
        sessionMapper.revokeByTokenHash(sha256(rawToken), toOffsetDateTime(Instant.now()), "LOGOUT");
    }

    private LoginResult issueTokens(UserEntity user, String refreshToken) {
        List<String> permissions = rolePermissionMapper.selectCodesByUserId(user.getId());
        String accessToken = jwtTokenService.issue(user.getId(), user.getUsername(), permissions);
        return new LoginResult(accessToken, jwtTokenService.expiresInSeconds(), refreshToken,
                properties.getRefreshToken().getTtl());
    }

    private String newSession(long userId, Instant now) {
        String token = randomToken();
        AuthSessionEntity session = new AuthSessionEntity();
        session.setUserId(userId);
        session.setTokenHash(sha256(token));
        session.setIssuedAt(toOffsetDateTime(now));
        session.setExpiresAt(toOffsetDateTime(now.plus(properties.getRefreshToken().getTtl())));
        sessionMapper.insert(session);
        return token;
    }

    private BizException lockedException() {
        long minutes = properties.getLogin().getLockDuration().toMinutes();
        return new BizException(IamErrorCode.ACCOUNT_LOCKED, "连续登录失败次数过多，账号已锁定 " + minutes + " 分钟");
    }

    private static String randomToken() {
        byte[] bytes = new byte[32];
        SECURE_RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /** Refresh Token 只存 SHA-256，数据库泄露也无法直接使用。 */
    static String sha256(String raw) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(raw.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(hash.length * 2);
            for (byte value : hash) {
                hex.append(Character.forDigit((value >> 4) & 0xF, 16)).append(Character.forDigit(value & 0xF, 16));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("JVM 不支持 SHA-256", ex);
        }
    }

    private static Instant toInstant(OffsetDateTime value) {
        return value == null ? null : value.toInstant();
    }

    private static OffsetDateTime toOffsetDateTime(Instant value) {
        return value == null ? null : value.atOffset(ZoneOffset.UTC);
    }
}
