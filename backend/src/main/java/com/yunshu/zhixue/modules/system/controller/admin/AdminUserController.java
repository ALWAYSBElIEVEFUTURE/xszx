package com.yunshu.zhixue.modules.system.controller.admin;

import com.yunshu.zhixue.common.response.ApiResponse;
import com.yunshu.zhixue.common.response.PageResult;
import com.yunshu.zhixue.common.util.WebUtils;
import com.yunshu.zhixue.modules.system.dto.BatchIdsRequest;
import com.yunshu.zhixue.modules.system.dto.BatchStatusRequest;
import com.yunshu.zhixue.modules.system.dto.CreateUserRequest;
import com.yunshu.zhixue.modules.system.dto.ResetPasswordResponse;
import com.yunshu.zhixue.modules.system.dto.RoleOptionItem;
import com.yunshu.zhixue.modules.system.dto.UpdateUserRequest;
import com.yunshu.zhixue.modules.system.dto.UserDetailResponse;
import com.yunshu.zhixue.modules.system.dto.UserListItem;
import com.yunshu.zhixue.modules.system.service.AdminUserAdminService;
import com.yunshu.zhixue.security.RequirePermission;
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
 * 管理端用户管理接口（A-M01 ~ A-M09）。
 */
@RestController
@RequestMapping("/api/admin/v1/users")
public class AdminUserController {

    private final AdminUserAdminService adminUserAdminService;

    public AdminUserController(AdminUserAdminService adminUserAdminService) {
        this.adminUserAdminService = adminUserAdminService;
    }

    /** A-M01 用户列表 */
    @GetMapping
    @RequirePermission("user:view")
    public ApiResponse<PageResult<UserListItem>> list(
            @RequestParam(value = "keyword", required = false) String keyword,
            @RequestParam(value = "roleId", required = false) Long roleId,
            @RequestParam(value = "status", required = false) Integer status,
            @RequestParam(value = "page", defaultValue = "1") int page,
            @RequestParam(value = "pageSize", defaultValue = "10") int pageSize) {
        return ApiResponse.ok(adminUserAdminService.list(keyword, roleId, status, page, pageSize));
    }

    /** A-M09 角色下拉选项（排除超管） */
    @GetMapping("/role-options")
    @RequirePermission("user:view")
    public ApiResponse<List<RoleOptionItem>> roleOptions() {
        return ApiResponse.ok(adminUserAdminService.roleOptions());
    }

    /** A-M02 新增用户 */
    @PostMapping
    @RequirePermission("user:add")
    public ApiResponse<Void> create(@Valid @RequestBody CreateUserRequest request,
                                    HttpServletRequest servletRequest) {
        adminUserAdminService.create(request, WebUtils.getClientIp(servletRequest));
        return ApiResponse.ok();
    }

    /** A-M03 编辑用户 */
    @PutMapping("/{id:\\d+}")
    @RequirePermission("user:edit")
    public ApiResponse<Void> update(@PathVariable("id") Long id,
                                    @Valid @RequestBody UpdateUserRequest request,
                                    HttpServletRequest servletRequest) {
        adminUserAdminService.update(id, request, WebUtils.getClientIp(servletRequest));
        return ApiResponse.ok();
    }

    /** A-M04 批量启用/禁用 */
    @PutMapping("/batch-status")
    @RequirePermission("user:edit")
    public ApiResponse<Void> batchStatus(@Valid @RequestBody BatchStatusRequest request,
                                         HttpServletRequest servletRequest) {
        adminUserAdminService.batchStatus(request, WebUtils.getClientIp(servletRequest));
        return ApiResponse.ok();
    }

    /** A-M05 删除用户 */
    @DeleteMapping("/{id:\\d+}")
    @RequirePermission("user:disable")
    public ApiResponse<Void> delete(@PathVariable("id") Long id, HttpServletRequest servletRequest) {
        adminUserAdminService.delete(id, WebUtils.getClientIp(servletRequest));
        return ApiResponse.ok();
    }

    /** A-M06 批量删除 */
    @DeleteMapping("/batch")
    @RequirePermission("user:disable")
    public ApiResponse<Void> batchDelete(@Valid @RequestBody BatchIdsRequest request,
                                         HttpServletRequest servletRequest) {
        adminUserAdminService.batchDelete(request, WebUtils.getClientIp(servletRequest));
        return ApiResponse.ok();
    }

    /** A-M07 重置为默认密码 */
    @PostMapping("/{id:\\d+}/reset-password")
    @RequirePermission("user:edit")
    public ApiResponse<ResetPasswordResponse> resetPassword(@PathVariable("id") Long id,
                                                            HttpServletRequest servletRequest) {
        return ApiResponse.ok(adminUserAdminService.resetPassword(id, WebUtils.getClientIp(servletRequest)));
    }

    /** A-M08 用户详情 */
    @GetMapping("/{id:\\d+}/detail")
    @RequirePermission("user:view")
    public ApiResponse<UserDetailResponse> detail(@PathVariable("id") Long id) {
        return ApiResponse.ok(adminUserAdminService.detail(id));
    }
}
