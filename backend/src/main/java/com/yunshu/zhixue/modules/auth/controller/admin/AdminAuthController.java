package com.yunshu.zhixue.modules.auth.controller.admin;

import com.yunshu.zhixue.common.constant.SecurityConstants;
import com.yunshu.zhixue.common.response.ApiResponse;
import com.yunshu.zhixue.modules.auth.dto.AdminLoginRequest;
import com.yunshu.zhixue.modules.auth.dto.AdminProfileResponse;
import com.yunshu.zhixue.modules.auth.dto.AvatarUpdateRequest;
import com.yunshu.zhixue.modules.auth.dto.TokenResponse;
import com.yunshu.zhixue.modules.auth.service.AdminAuthService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 管理端认证接口（A-A01 ~ A-A04），前缀 /api/admin/v1/auth。
 */
@RestController
@RequestMapping("/api/admin/v1/auth")
public class AdminAuthController {

    private final AdminAuthService adminAuthService;

    public AdminAuthController(AdminAuthService adminAuthService) {
        this.adminAuthService = adminAuthService;
    }

    @PostMapping("/login")
    public ApiResponse<TokenResponse> login(HttpServletRequest servletRequest,
                                            @Valid @RequestBody AdminLoginRequest request) {
        return ApiResponse.ok(adminAuthService.login(request, resolveClientIp(servletRequest)));
    }

    @PostMapping("/refresh")
    public ApiResponse<TokenResponse> refresh(
            @RequestHeader(value = SecurityConstants.HEADER_REFRESH_TOKEN, required = false) String refreshToken) {
        return ApiResponse.ok(adminAuthService.refresh(refreshToken));
    }

    @PostMapping("/logout")
    public ApiResponse<Void> logout(
            HttpServletRequest servletRequest,
            @RequestHeader(value = SecurityConstants.HEADER_AUTHORIZATION, required = false) String authorization,
            @RequestHeader(value = SecurityConstants.HEADER_REFRESH_TOKEN, required = false) String refreshToken) {
        adminAuthService.logout(authorization, refreshToken, resolveClientIp(servletRequest));
        return ApiResponse.ok();
    }

    @GetMapping("/profile")
    public ApiResponse<AdminProfileResponse> profile() {
        return ApiResponse.ok(adminAuthService.profile());
    }

    @PutMapping("/avatar")
    public ApiResponse<AdminProfileResponse> updateAvatar(@Valid @RequestBody AvatarUpdateRequest request) {
        return ApiResponse.ok(adminAuthService.updateAvatar(request));
    }

    private String resolveClientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        String realIp = request.getHeader("X-Real-IP");
        if (realIp != null && !realIp.isBlank()) {
            return realIp.trim();
        }
        return request.getRemoteAddr();
    }
}
