package com.bms.platform.iam.infra.security;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * IAM 配置（application.yml 的 {@code bms.iam}）。
 *
 * <p>JWT 密钥只能来自环境变量 {@code BMS_JWT_SECRET}，配置文件中不提供默认值。
 */
@ConfigurationProperties(prefix = "bms.iam")
public class IamProperties {

    private final Jwt jwt = new Jwt();

    private final RefreshToken refreshToken = new RefreshToken();

    private final Login login = new Login();

    public Jwt getJwt() {
        return jwt;
    }

    public RefreshToken getRefreshToken() {
        return refreshToken;
    }

    public Login getLogin() {
        return login;
    }

    /** JWT 设置。 */
    public static class Jwt {

        private String secret = "";

        private String issuer = "bms-platform";

        private Duration accessTokenTtl = Duration.ofMinutes(30);

        public String getSecret() {
            return secret;
        }

        public void setSecret(String secret) {
            this.secret = secret;
        }

        public String getIssuer() {
            return issuer;
        }

        public void setIssuer(String issuer) {
            this.issuer = issuer;
        }

        public Duration getAccessTokenTtl() {
            return accessTokenTtl;
        }

        public void setAccessTokenTtl(Duration accessTokenTtl) {
            this.accessTokenTtl = accessTokenTtl;
        }
    }

    /** Refresh Token 设置（HttpOnly、Secure、SameSite=Strict 的 Cookie）。 */
    public static class RefreshToken {

        private Duration ttl = Duration.ofDays(7);

        private String cookieName = "refresh_token";

        private String cookiePath = "/api/v1/auth";

        public Duration getTtl() {
            return ttl;
        }

        public void setTtl(Duration ttl) {
            this.ttl = ttl;
        }

        public String getCookieName() {
            return cookieName;
        }

        public void setCookieName(String cookieName) {
            this.cookieName = cookieName;
        }

        public String getCookiePath() {
            return cookiePath;
        }

        public void setCookiePath(String cookiePath) {
            this.cookiePath = cookiePath;
        }
    }

    /** 登录安全设置。 */
    public static class Login {

        private int maxFailures = 5;

        private Duration lockDuration = Duration.ofMinutes(15);

        public int getMaxFailures() {
            return maxFailures;
        }

        public void setMaxFailures(int maxFailures) {
            this.maxFailures = maxFailures;
        }

        public Duration getLockDuration() {
            return lockDuration;
        }

        public void setLockDuration(Duration lockDuration) {
            this.lockDuration = lockDuration;
        }
    }
}
