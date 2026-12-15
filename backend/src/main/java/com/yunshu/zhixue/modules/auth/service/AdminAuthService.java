package com.yunshu.zhixue.modules.auth.service;

import com.yunshu.zhixue.common.constant.SecurityConstants;
import com.yunshu.zhixue.common.exception.BizException;
import com.yunshu.zhixue.common.exception.ErrorCode;
import com.yunshu.zhixue.config.JwtProperties;
import com.yunshu.zhixue.modules.auth.dto.AdminLoginRequest;
import com.yunshu.zhixue.modules.auth.dto.AdminProfileResponse;
import com.yunshu.zhixue.modules.auth.dto.AvatarUpdateRequest;
import com.yunshu.zhixue.modules.auth.dto.TokenResponse;
import com.yunshu.zhixue.modules.system.entity.AdminUser;
import com.yunshu.zhixue.modules.system.service.AdminAccountQueryService;
import com.yunshu.zhixue.modules.system.service.OperationLogService;
import com.yunshu.zhixue.security.AdminAuthContext;
import com.yunshu.zhixue.security.JwtTokenService;
import com.yunshu.zhixue.security.LoginUser;
import com.yunshu.zhixue.security.SecurityUtils;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Date;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/**
 * 管理端认证业务（A-A01 ~ A-A04）：
 * 登录（5 次失败锁 5 分钟）、双令牌签发与刷新轮换、登出黑名单、当前管理员信息。
 */
@Service
public class AdminAuthService {

    private static final String LOGIN_FAIL_KEY_PREFIX = "login:fail:admin:";
    private static final String REFRESH_TOKEN_KEY_PREFIX = "auth:refresh:admin:";
    private static final int LOCK_THRESHOLD = 5;
    private static final Duration LOCK_DURATION = Duration.ofMinutes(5);

    private final AdminAccountQueryService adminAccountQueryService;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenService jwtTokenService;
    private final JwtProperties jwtProperties;
    private final StringRedisTemplate stringRedisTemplate;
    private final OperationLogService operationLogService;

    public AdminAuthService(AdminAccountQueryService adminAccountQueryService,
                            PasswordEncoder passwordEncoder,
                            JwtTokenService jwtTokenService,
                            JwtProperties jwtProperties,
                            StringRedisTemplate stringRedisTemplate,
                            OperationLogService operationLogService) {
        this.adminAccountQueryService = adminAccountQueryService;
        this.passwordEncoder = passwordEncoder;
        this.jwtTokenService = jwtTokenService;
        this.jwtProperties = jwtProperties;
        this.stringRedisTemplate = stringRedisTemplate;
        this.operationLogService = operationLogService;
    }

    /**
     * A-A01 后台登录：account 为用户名或手机号。
     */
    public TokenResponse login(AdminLoginRequest request, String ip) {
        String account = request.getAccount().trim();
        String failKey = LOGIN_FAIL_KEY_PREFIX + account;
        ensureNotLocked(failKey);

        AdminUser user = adminAccountQueryService.findByAccount(account);
        boolean passwordMatched = user != null
                && passwordEncoder.matches(request.getPassword(), user.getPasswordHash());
        if (!passwordMatched) {
            recordLoginFailure(failKey);
        }

        if (user.getStatus() == null || user.getStatus() != 1) {
            throw new BizException(ErrorCode.ADMIN_ACCOUNT_DISABLED);
        }

        stringRedisTemplate.delete(failKey);
        adminAccountQueryService.updateLastLogin(user.getId());
        TokenResponse tokens = issueTokens(user.getId(), user.getUsername());
        operationLogService.record(user.getId(), user.getUsername(), "登录", "登录会话",
                user.getUsername(), ip);
        return tokens;
    }

    /**
     * A-A02 刷新令牌：校验旧 refreshToken 有效后轮换签发新双令牌，旧 refreshToken 立即失效。
     */
    public TokenResponse refresh(String refreshToken) {
        if (refreshToken == null || refreshToken.isBlank()) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        Claims claims;
        try {
            claims = jwtTokenService.parseRefreshToken(refreshToken, SecurityConstants.AUD_ADMIN);
        } catch (JwtException | IllegalArgumentException ex) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        String jti = claims.getId();
        if (jti == null) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        String refreshKey = REFRESH_TOKEN_KEY_PREFIX + jti;
        String storedUserId = stringRedisTemplate.opsForValue().get(refreshKey);
        if (storedUserId == null || !storedUserId.equals(claims.getSubject())) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }

        Long userId;
        try {
            userId = Long.valueOf(claims.getSubject());
        } catch (NumberFormatException ex) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        AdminAuthContext context = adminAccountQueryService.loadContext(userId);
        stringRedisTemplate.delete(refreshKey);
        if (context == null || !context.enabled()) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        return issueTokens(context.userId(), context.account());
    }

    /**
     * A-A03 登出：accessToken 的 jti 进黑名单，refreshToken 失效，幂等。
     */
    public void logout(String authorizationHeader, String refreshToken, String ip) {
        Long logUserId = null;
        String logAccount = null;
        if (authorizationHeader != null && authorizationHeader.startsWith(SecurityConstants.TOKEN_PREFIX)) {
            String accessToken = authorizationHeader.substring(SecurityConstants.TOKEN_PREFIX.length());
            try {
                Claims claims = jwtTokenService.parseAccessToken(accessToken, SecurityConstants.AUD_ADMIN);
                blacklistAccessToken(claims);
                logUserId = parseUserId(claims.getSubject());
                logAccount = claims.get("account", String.class);
            } catch (JwtException | IllegalArgumentException ignored) {
                // 幂等：accessToken 已失效时忽略
            }
        }
        if (refreshToken != null && !refreshToken.isBlank()) {
            try {
                Claims claims = jwtTokenService.parseRefreshToken(refreshToken, SecurityConstants.AUD_ADMIN);
                if (claims.getId() != null) {
                    stringRedisTemplate.delete(REFRESH_TOKEN_KEY_PREFIX + claims.getId());
                }
                if (logUserId == null) {
                    logUserId = parseUserId(claims.getSubject());
                    logAccount = claims.get("account", String.class);
                }
            } catch (JwtException | IllegalArgumentException ignored) {
                // 幂等：refreshToken 已失效时忽略
            }
        }
        if (logUserId != null && logAccount != null) {
            operationLogService.record(logUserId, logAccount, "登出", "登录会话", logAccount, ip);
        }
    }

    private Long parseUserId(String subject) {
        try {
            return subject == null ? null : Long.valueOf(subject);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    /**
     * A-A04 当前管理员信息：账号、角色与叶子权限码集合。
     */
    public AdminProfileResponse profile() {
        LoginUser loginUser = SecurityUtils.getCurrentUser();
        AdminAuthContext context = adminAccountQueryService.loadContext(loginUser.userId());
        if (context == null || !context.enabled()) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        Set<String> permissions = context.permissions() == null ? Set.of() : context.permissions();
        List<String> sortedPermissions = permissions.stream().sorted().toList();
        return new AdminProfileResponse(context.userId(), context.account(), context.roleId(),
                context.roleName(), context.roleCode(), context.avatar(), sortedPermissions);
    }

    /**
     * 更新当前管理员头像：仅允许站内 /files/** 图片直链，传空表示恢复默认（首字占位）。
     */
    public AdminProfileResponse updateAvatar(AvatarUpdateRequest request) {
        LoginUser loginUser = SecurityUtils.getCurrentUser();
        String avatar = request.getAvatar();
        if (avatar != null) {
            avatar = avatar.trim();
            if (avatar.isEmpty()) {
                avatar = null;
            }
        }
        if (avatar != null && (!avatar.startsWith("/files/") || avatar.contains("..") || avatar.length() > 500)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "头像地址不合法");
        }
        adminAccountQueryService.updateAvatar(loginUser.userId(), avatar);
        return profile();
    }

    private void ensureNotLocked(String failKey) {
        String countValue = stringRedisTemplate.opsForValue().get(failKey);
        if (countValue == null) {
            return;
        }
        int count;
        try {
            count = Integer.parseInt(countValue);
        } catch (NumberFormatException ex) {
            return;
        }
        if (count >= LOCK_THRESHOLD) {
            Long ttlSeconds = stringRedisTemplate.getExpire(failKey, TimeUnit.SECONDS);
            long minutes = ttlSeconds != null && ttlSeconds > 0 ? (ttlSeconds + 59) / 60 : 5;
            throw new BizException(ErrorCode.ADMIN_ACCOUNT_LOCKED,
                    "账号已锁定，请 " + minutes + " 分钟后重试");
        }
    }

    private void recordLoginFailure(String failKey) {
        Long count = stringRedisTemplate.opsForValue().increment(failKey);
        if (count != null && count == 1L) {
            stringRedisTemplate.expire(failKey, LOCK_DURATION);
        }
        if (count != null && count >= LOCK_THRESHOLD) {
            stringRedisTemplate.expire(failKey, LOCK_DURATION);
            throw new BizException(ErrorCode.ADMIN_ACCOUNT_LOCKED,
                    "账号已锁定，请 " + LOCK_DURATION.toMinutes() + " 分钟后重试");
        }
        throw new BizException(ErrorCode.ADMIN_CREDENTIALS_INVALID);
    }

    private TokenResponse issueTokens(Long userId, String account) {
        String accessToken = jwtTokenService.createAccessToken(SecurityConstants.AUD_ADMIN, userId, account);
        String refreshToken = jwtTokenService.createRefreshToken(SecurityConstants.AUD_ADMIN, userId, account);
        Claims refreshClaims = jwtTokenService.parseRefreshToken(refreshToken, SecurityConstants.AUD_ADMIN);
        stringRedisTemplate.opsForValue().set(
                REFRESH_TOKEN_KEY_PREFIX + refreshClaims.getId(),
                String.valueOf(userId),
                jwtProperties.getRefreshTokenTtl());
        return new TokenResponse(accessToken, refreshToken);
    }

    private void blacklistAccessToken(Claims claims) {
        String jti = claims.getId();
        Date expiration = claims.getExpiration();
        if (jti == null || expiration == null) {
            return;
        }
        long ttlMillis = expiration.getTime() - System.currentTimeMillis();
        if (ttlMillis > 0) {
            stringRedisTemplate.opsForValue().set(
                    SecurityConstants.TOKEN_BLACKLIST_PREFIX + jti,
                    "1",
                    Duration.ofMillis(ttlMillis));
        }
    }
}
