package com.yunshu.zhixue.modules.system.controller.admin;

import com.yunshu.zhixue.common.response.ApiResponse;
import com.yunshu.zhixue.common.util.WebUtils;
import com.yunshu.zhixue.modules.system.dto.CreateRoleRequest;
import com.yunshu.zhixue.modules.system.dto.PermissionTreeGroup;
import com.yunshu.zhixue.modules.system.dto.RoleListItem;
import com.yunshu.zhixue.modules.system.dto.SaveRolePermissionsRequest;
import com.yunshu.zhixue.modules.system.service.RoleAdminService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 管理端角色权限接口（A-L01 ~ A-L05，仅超级管理员可访问）。
 */
@RestController
@RequestMapping("/api/admin/v1")
public class RoleController {

    private final RoleAdminService roleAdminService;

    public RoleController(RoleAdminService roleAdminService) {
        this.roleAdminService = roleAdminService;
    }

    /** A-L01 角色卡片列表 */
    @GetMapping("/roles")
    public ApiResponse<List<RoleListItem>> listRoles() {
        return ApiResponse.ok(roleAdminService.listRoles());
    }

    /** A-L02 新增角色 */
    @PostMapping("/roles")
    public ApiResponse<Void> createRole(@Valid @RequestBody CreateRoleRequest request,
                                        HttpServletRequest servletRequest) {
        roleAdminService.createRole(request, WebUtils.getClientIp(servletRequest));
        return ApiResponse.ok();
    }

    /** A-L03 删除角色 */
    @DeleteMapping("/roles/{id:\\d+}")
    public ApiResponse<Void> deleteRole(@PathVariable("id") Long id, HttpServletRequest servletRequest) {
        roleAdminService.deleteRole(id, WebUtils.getClientIp(servletRequest));
        return ApiResponse.ok();
    }

    /** A-L04 权限树（含已勾选状态，roleId 可缺省） */
    @GetMapping("/permissions/tree")
    public ApiResponse<List<PermissionTreeGroup>> permissionTree(
            @RequestParam(value = "roleId", required = false) Long roleId) {
        return ApiResponse.ok(roleAdminService.permissionTree(roleId));
    }

    /** A-L05 保存角色权限（叶子权限 id 全量覆盖） */
    @PutMapping("/roles/{id:\\d+}/permissions")
    public ApiResponse<Void> savePermissions(@PathVariable("id") Long id,
                                             @Valid @RequestBody SaveRolePermissionsRequest request,
                                             HttpServletRequest servletRequest) {
        roleAdminService.savePermissions(id, request, WebUtils.getClientIp(servletRequest));
        return ApiResponse.ok();
    }
}
