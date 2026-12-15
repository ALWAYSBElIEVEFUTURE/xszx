package com.yunshu.zhixue.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * 双端独立 JWT 配置：两端各自签发/验签密钥，令牌互不通用。
 */
@ConfigurationProperties(prefix = "app.jwt")
public class JwtProperties {

    /** accessToken 有效期，默认 2h */
    private Duration accessTokenTtl = Duration.ofHours(2);
    /** refreshToken 有效期，默认 14d */
    private Duration refreshTokenTtl = Duration.ofDays(14);
    private Endpoint portal = new Endpoint();
    private Endpoint admin = new Endpoint();

    public static class Endpoint {
        private String secret;

        public String getSecret() {
            return secret;
        }

        public void setSecret(String secret) {
            this.secret = secret;
        }
    }

    public Duration getAccessTokenTtl() {
        return accessTokenTtl;
    }

    public void setAccessTokenTtl(Duration accessTokenTtl) {
        this.accessTokenTtl = accessTokenTtl;
    }

    public Duration getRefreshTokenTtl() {
        return refreshTokenTtl;
    }

    public void setRefreshTokenTtl(Duration refreshTokenTtl) {
        this.refreshTokenTtl = refreshTokenTtl;
    }

    public Endpoint getPortal() {
        return portal;
    }

    public void setPortal(Endpoint portal) {
        this.portal = portal;
    }

    public Endpoint getAdmin() {
        return admin;
    }

    public void setAdmin(Endpoint admin) {
        this.admin = admin;
    }
}
