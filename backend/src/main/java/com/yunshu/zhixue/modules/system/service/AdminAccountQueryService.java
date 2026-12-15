package com.yunshu.zhixue.modules.system.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.yunshu.zhixue.common.constant.SecurityConstants;
import com.yunshu.zhixue.modules.system.entity.AdminUser;
import com.yunshu.zhixue.modules.system.entity.Role;
import com.yunshu.zhixue.modules.system.mapper.AdminUserMapper;
import com.yunshu.zhixue.modules.system.mapper.PermissionMapper;
import com.yunshu.zhixue.modules.system.mapper.RoleMapper;
import com.yunshu.zhixue.security.AdminAuthContext;
import com.yunshu.zhixue.security.AdminAuthContextLoader;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 后台账号查询服务：为认证模块提供账号查询与认证上下文装载能力。
 */
@Service
public class AdminAccountQueryService implements AdminAuthContextLoader {

    private final AdminUserMapper adminUserMapper;
    private final RoleMapper roleMapper;
    private final PermissionMapper permissionMapper;

    public AdminAccountQueryService(AdminUserMapper adminUserMapper,
                                    RoleMapper roleMapper,
                                    PermissionMapper permissionMapper) {
        this.adminUserMapper = adminUserMapper;
        this.roleMapper = roleMapper;
        this.permissionMapper = permissionMapper;
    }

    /**
     * 按登录账号查询后台用户：先按用户名命中，未命中再按手机号命中（04 文档 Q4）。
     */
    public AdminUser findByAccount(String account) {
        if (account == null || account.isBlank()) {
            return null;
        }
        String trimmed = account.trim();
        AdminUser user = adminUserMapper.selectOne(new LambdaQueryWrapper<AdminUser>()
                .eq(AdminUser::getUsername, trimmed)
                .last("LIMIT 1"));
        if (user != null) {
            return user;
        }
        return adminUserMapper.selectOne(new LambdaQueryWrapper<AdminUser>()
                .eq(AdminUser::getMobile, trimmed)
                .last("LIMIT 1"));
    }

    @Override
    public AdminAuthContext loadContext(Long adminUserId) {
        if (adminUserId == null) {
            return null;
        }
        AdminUser user = adminUserMapper.selectById(adminUserId);
        if (user == null) {
            return null;
        }
        Role role = roleMapper.selectById(user.getRoleId());
        if (role == null) {
            return null;
        }
        Set<String> permissions;
        if (SecurityConstants.ROLE_SUPER_ADMIN.equals(role.getCode())) {
            // 超级管理员直接拥有全部叶子权限码（04 文档 A-A04）
            permissions = new HashSet<>(permissionMapper.selectAllLeafCodes());
        } else {
            permissions = new HashSet<>(permissionMapper.selectLeafCodesByRoleId(role.getId()));
        }
        boolean enabled = user.getStatus() != null && user.getStatus() == 1;
        return new AdminAuthContext(user.getId(), user.getUsername(), role.getId(), role.getName(),
                role.getCode(), user.getAvatar(), enabled, permissions);
    }

    public List<String> listAllLeafCodes() {
        return permissionMapper.selectAllLeafCodes();
    }

    public void updateLastLogin(Long adminUserId) {
        adminUserMapper.update(null, new LambdaUpdateWrapper<AdminUser>()
                .eq(AdminUser::getId, adminUserId)
                .set(AdminUser::getLastLoginAt, LocalDateTime.now(ZoneOffset.UTC)));
    }

    public void updateAvatar(Long adminUserId, String avatar) {
        adminUserMapper.update(null, new LambdaUpdateWrapper<AdminUser>()
                .eq(AdminUser::getId, adminUserId)
                .set(AdminUser::getAvatar, avatar));
    }

    public void updatePasswordHash(Long adminUserId, String passwordHash) {
        adminUserMapper.update(null, new LambdaUpdateWrapper<AdminUser>()
                .eq(AdminUser::getId, adminUserId)
                .set(AdminUser::getPasswordHash, passwordHash));
    }

    /**
     * 查询内置超级管理员账号（is_builtin = 1）。
     */
    public AdminUser findBuiltinAdmin() {
        return adminUserMapper.selectOne(new LambdaQueryWrapper<AdminUser>()
                .eq(AdminUser::getIsBuiltin, 1)
                .orderByAsc(AdminUser::getId)
                .last("LIMIT 1"));
    }
}
