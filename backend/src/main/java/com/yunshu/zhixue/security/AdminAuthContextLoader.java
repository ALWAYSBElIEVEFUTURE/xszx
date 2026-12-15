package com.yunshu.zhixue.security;

/**
 * 管理端认证上下文装载接口，由 system 模块实现。
 */
public interface AdminAuthContextLoader {

    /**
     * 按后台用户 ID 装载账号状态、角色与叶子权限码集合；账号或角色不存在时返回 null。
     */
    AdminAuthContext loadContext(Long adminUserId);
}
