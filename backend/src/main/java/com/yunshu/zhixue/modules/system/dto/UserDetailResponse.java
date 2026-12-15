package com.yunshu.zhixue.modules.system.dto;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 后台用户详情（A-M08）。
 */
public record UserDetailResponse(
        Long id,
        String username,
        String mobile,
        String email,
        String avatarUrl,
        Long roleId,
        String roleName,
        String roleCode,
        Integer status,
        Integer isBuiltin,
        LocalDateTime lastLoginAt,
        LocalDateTime createdAt,
        List<UserRecentOperation> recentOperations
) {
}
