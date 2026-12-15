package com.yunshu.zhixue.common.constant;

/**
 * 认证鉴权相关常量（04 文档 2.2 / 2.8）。
 */
public final class SecurityConstants {

    private SecurityConstants() {
    }

    public static final String HEADER_AUTHORIZATION = "Authorization";
    public static final String HEADER_REFRESH_TOKEN = "X-Refresh-Token";
    public static final String TOKEN_PREFIX = "Bearer ";

    /** JWT 端标识：学员端 */
    public static final String AUD_PORTAL = "portal";
    /** JWT 端标识：管理端 */
    public static final String AUD_ADMIN = "admin";

    public static final String ROLE_SUPER_ADMIN = "super_admin";

    /** 登出 / 禁用后失效的 access token 黑名单 key 前缀 */
    public static final String TOKEN_BLACKLIST_PREFIX = "token:blacklist:";
}
