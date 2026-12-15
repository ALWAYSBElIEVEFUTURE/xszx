package com.yunshu.zhixue.security;

import java.util.Set;

/**
 * 管理端账号认证上下文：账号状态、角色与该角色的叶子权限码集合。
 * 由管理端 JWT 过滤器按请求从数据库装载（04 文档 2.8 X9）。
 */
public record AdminAuthContext(
        Long userId,
        String account,
        Long roleId,
        String roleName,
        String roleCode,
        String avatar,
        boolean enabled,
        Set<String> permissions
) {
}
