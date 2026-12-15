package com.yunshu.zhixue.modules.system.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * 保存角色权限请求（A-L05），仅传叶子权限 id。
 */
public class SaveRolePermissionsRequest {

    @NotNull(message = "权限列表不能为空")
    @Size(max = 100, message = "权限数量超出限制")
    private List<Long> permissionIds;

    public List<Long> getPermissionIds() {
        return permissionIds;
    }

    public void setPermissionIds(List<Long> permissionIds) {
        this.permissionIds = permissionIds;
    }
}
