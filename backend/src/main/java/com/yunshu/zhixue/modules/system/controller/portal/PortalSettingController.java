package com.yunshu.zhixue.modules.system.controller.portal;

import com.yunshu.zhixue.common.response.ApiResponse;
import com.yunshu.zhixue.modules.system.dto.SystemSettingResponse;
import com.yunshu.zhixue.modules.system.service.SystemSettingService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 学员端公开站点配置接口（P-S01）：与后台系统设置同一份数据与兜底口径。
 */
@RestController
@RequestMapping("/api/portal/v1/settings")
public class PortalSettingController {

    private final SystemSettingService systemSettingService;

    public PortalSettingController(SystemSettingService systemSettingService) {
        this.systemSettingService = systemSettingService;
    }

    @GetMapping
    public ApiResponse<SystemSettingResponse> getSettings() {
        return ApiResponse.ok(systemSettingService.getSettings());
    }
}
