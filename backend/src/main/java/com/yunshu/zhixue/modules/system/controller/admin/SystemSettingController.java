package com.yunshu.zhixue.modules.system.controller.admin;

import com.yunshu.zhixue.common.response.ApiResponse;
import com.yunshu.zhixue.common.util.WebUtils;
import com.yunshu.zhixue.modules.system.dto.SystemSettingResponse;
import com.yunshu.zhixue.modules.system.dto.UpdateSystemSettingRequest;
import com.yunshu.zhixue.modules.system.service.SystemSettingService;
import com.yunshu.zhixue.security.RequirePermission;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 系统基本信息设置接口（A-T01 ~ A-T03）。
 */
@RestController
@RequestMapping("/api/admin/v1/settings")
public class SystemSettingController {

    private final SystemSettingService systemSettingService;

    public SystemSettingController(SystemSettingService systemSettingService) {
        this.systemSettingService = systemSettingService;
    }

    /** A-T01 获取设置（登录即可） */
    @GetMapping
    public ApiResponse<SystemSettingResponse> getSettings() {
        return ApiResponse.ok(systemSettingService.getSettings());
    }

    /** A-T02 保存设置 */
    @PutMapping
    @RequirePermission("system:setting")
    public ApiResponse<SystemSettingResponse> updateSettings(@Valid @RequestBody UpdateSystemSettingRequest request,
                                                             HttpServletRequest servletRequest) {
        return ApiResponse.ok(systemSettingService.updateSettings(request, WebUtils.getClientIp(servletRequest)));
    }

    /** A-T03 恢复默认设置 */
    @PostMapping("/reset")
    @RequirePermission("system:setting")
    public ApiResponse<SystemSettingResponse> resetSettings(HttpServletRequest servletRequest) {
        return ApiResponse.ok(systemSettingService.resetSettings(WebUtils.getClientIp(servletRequest)));
    }
}
