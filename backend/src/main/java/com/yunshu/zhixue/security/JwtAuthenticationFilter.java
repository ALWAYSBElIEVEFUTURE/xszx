package com.yunshu.zhixue.security;

import com.yunshu.zhixue.common.constant.SecurityConstants;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Set;

/**
 * 双端 JWT 认证过滤器：按请求路径分区校验对应端的 accessToken，
 * 校验登出黑名单后写入当前用户上下文。
 * <p>
 * 管理端权限码按请求从数据库装载（04 文档 2.8 X9），由 system / auth 模块接入时补充；
 * 当前骨架阶段权限集合为空。
 */
@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(JwtAuthenticationFilter.class);

    private final JwtTokenService jwtTokenService;
    private final StringRedisTemplate stringRedisTemplate;
    private final AdminAuthContextLoader adminAuthContextLoader;

    public JwtAuthenticationFilter(JwtTokenService jwtTokenService,
                                   StringRedisTemplate stringRedisTemplate,
                                   AdminAuthContextLoader adminAuthContextLoader) {
        this.jwtTokenService = jwtTokenService;
        this.stringRedisTemplate = stringRedisTemplate;
        this.adminAuthContextLoader = adminAuthContextLoader;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        String audience = resolveAudience(request.getRequestURI());
        String header = request.getHeader(SecurityConstants.HEADER_AUTHORIZATION);
        if (audience == null || header == null || !header.startsWith(SecurityConstants.TOKEN_PREFIX)) {
            filterChain.doFilter(request, response);
            return;
        }

        String token = header.substring(SecurityConstants.TOKEN_PREFIX.length());
        try {
            Claims claims = jwtTokenService.parseAccessToken(token, audience);
            String jti = claims.getId();
            if (jti != null && Boolean.TRUE.equals(
                    stringRedisTemplate.hasKey(SecurityConstants.TOKEN_BLACKLIST_PREFIX + jti))) {
                filterChain.doFilter(request, response);
                return;
            }
            Long userId = Long.valueOf(claims.getSubject());
            String account = claims.get("account", String.class);
            Set<String> permissions = Set.of();
            String roleCode = null;
            if (SecurityConstants.AUD_ADMIN.equals(audience)) {
                // 管理端权限上下文按请求从数据库装载（X9）：账号被删/禁用或角色失效时不认证
                AdminAuthContext context = adminAuthContextLoader.loadContext(userId);
                if (context == null || !context.enabled()) {
                    SecurityContextHolder.clearContext();
                    filterChain.doFilter(request, response);
                    return;
                }
                account = context.account();
                roleCode = context.roleCode();
                permissions = context.permissions() == null ? Set.of() : context.permissions();
            }
            LoginUser loginUser = new LoginUser(userId, account, audience, roleCode, permissions);
            UsernamePasswordAuthenticationToken authentication =
                    new UsernamePasswordAuthenticationToken(loginUser, null, Set.of());
            SecurityContextHolder.getContext().setAuthentication(authentication);
        } catch (JwtException | IllegalArgumentException ex) {
            log.debug("Invalid access token: {}", ex.getMessage());
            SecurityContextHolder.clearContext();
        } catch (Exception ex) {
            log.warn("Token verification failed", ex);
            SecurityContextHolder.clearContext();
        }
        filterChain.doFilter(request, response);
    }

    private String resolveAudience(String uri) {
        if (uri.startsWith("/api/portal/")) {
            return SecurityConstants.AUD_PORTAL;
        }
        if (uri.startsWith("/api/admin/")) {
            return SecurityConstants.AUD_ADMIN;
        }
        return null;
    }
}
