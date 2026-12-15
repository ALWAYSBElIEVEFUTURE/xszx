package com.yunshu.zhixue.security;

import com.yunshu.zhixue.common.constant.SecurityConstants;
import com.yunshu.zhixue.config.JwtProperties;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;

/**
 * 双端独立 JWT 签发与校验服务（04 文档 2.2）。
 * 令牌仅携带 sub / aud / account / jti 与类型，不写角色与权限码。
 */
@Service
public class JwtTokenService {

    private static final String CLAIM_ACCOUNT = "account";
    private static final String CLAIM_TOKEN_TYPE = "typ";
    private static final String TYPE_ACCESS = "access";
    private static final String TYPE_REFRESH = "refresh";

    private final JwtProperties properties;

    public JwtTokenService(JwtProperties properties) {
        this.properties = properties;
    }

    public String createAccessToken(String audience, Long userId, String account) {
        return createToken(audience, userId, account, TYPE_ACCESS, properties.getAccessTokenTtl());
    }

    public String createRefreshToken(String audience, Long userId, String account) {
        return createToken(audience, userId, account, TYPE_REFRESH, properties.getRefreshTokenTtl());
    }

    /**
     * 校验并解析 accessToken；端标识（aud）不匹配或签名无效时抛出 JwtException。
     */
    public Claims parseAccessToken(String token, String audience) {
        Claims claims = parse(token, audience);
        if (!TYPE_ACCESS.equals(claims.get(CLAIM_TOKEN_TYPE, String.class))) {
            throw new io.jsonwebtoken.JwtException("Token is not an access token");
        }
        return claims;
    }

    /**
     * 校验并解析 refreshToken。
     */
    public Claims parseRefreshToken(String token, String audience) {
        Claims claims = parse(token, audience);
        if (!TYPE_REFRESH.equals(claims.get(CLAIM_TOKEN_TYPE, String.class))) {
            throw new io.jsonwebtoken.JwtException("Token is not a refresh token");
        }
        return claims;
    }

    private Claims parse(String token, String audience) {
        return Jwts.parser()
                .verifyWith(signingKey(audience))
                .requireAudience(audience)
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }

    private String createToken(String audience, Long userId, String account, String type, Duration ttl) {
        Instant now = Instant.now();
        Instant expiration = now.plus(ttl);
        return Jwts.builder()
                .id(UUID.randomUUID().toString())
                .subject(String.valueOf(userId))
                .audience().add(audience).and()
                .claim(CLAIM_ACCOUNT, account)
                .claim(CLAIM_TOKEN_TYPE, type)
                .issuedAt(Date.from(now))
                .expiration(Date.from(expiration))
                .signWith(signingKey(audience))
                .compact();
    }

    private SecretKey signingKey(String audience) {
        String secret;
        if (SecurityConstants.AUD_PORTAL.equals(audience)) {
            secret = properties.getPortal().getSecret();
        } else if (SecurityConstants.AUD_ADMIN.equals(audience)) {
            secret = properties.getAdmin().getSecret();
        } else {
            throw new IllegalArgumentException("Unknown token audience: " + audience);
        }
        return Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
    }
}
