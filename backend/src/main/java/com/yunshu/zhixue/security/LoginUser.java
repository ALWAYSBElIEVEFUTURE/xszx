package com.yunshu.zhixue.security;

import java.util.Set;

/**
 * 当前登录用户上下文。
 * 管理端权限集合按请求从数据库装载（04 文档 2.8 X9），令牌中不携带权限码。
 */
public record LoginUser(Long userId, String account, String audience, String roleCode, Set<String> permissions) {

    public boolean hasPermission(String permissionCode) {
        return permissions != null && permissions.contains(permissionCode);
    }
}
