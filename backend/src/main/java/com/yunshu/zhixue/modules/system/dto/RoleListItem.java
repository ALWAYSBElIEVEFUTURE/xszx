package com.yunshu.zhixue.modules.system.dto;

import java.util.List;

/**
 * 角色卡片列表项（A-L01）。
 */
public record RoleListItem(
        Long id,
        String name,
        String code,
        String description,
        long userCount,
        boolean isSuperAdmin,
        List<String> permissions
) {
}
