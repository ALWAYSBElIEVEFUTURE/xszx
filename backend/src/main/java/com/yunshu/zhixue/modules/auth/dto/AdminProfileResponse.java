package com.yunshu.zhixue.modules.auth.dto;

import java.util.List;

/**
 * 当前管理员信息响应（A-A04）：供前端回填菜单与按钮权限上下文。
 */
public record AdminProfileResponse(
        Long id,
        String account,
        Long roleId,
        String roleName,
        String roleCode,
        String avatar,
        List<String> permissions
) {
}
