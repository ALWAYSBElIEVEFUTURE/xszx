package com.yunshu.zhixue.modules.portal.controller;

import com.yunshu.zhixue.common.constant.SecurityConstants;
import com.yunshu.zhixue.common.response.ApiResponse;
import com.yunshu.zhixue.modules.portal.dto.PortalDtos;
import com.yunshu.zhixue.modules.portal.service.PortalAuthService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 学员端认证接口（P-A01 ~ P-A08）。
 */
@RestController
@RequestMapping("/api/portal/v1/auth")
public class PortalAuthController {

    private final PortalAuthService authService;

    public PortalAuthController(PortalAuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/sms-code")
    public ApiResponse<PortalDtos.SmsCodeResponse> sendSmsCode(@RequestBody PortalDtos.SmsCodeRequest request) {
        return ApiResponse.ok(authService.sendSmsCode(request));
    }

    @PostMapping("/register")
    public ApiResponse<PortalDtos.TokenPair> register(@RequestBody PortalDtos.RegisterRequest request) {
        return ApiResponse.ok(authService.register(request));
    }

    @PostMapping("/login/password")
    public ApiResponse<PortalDtos.TokenPair> loginByPassword(@RequestBody PortalDtos.PasswordLoginRequest request) {
        return ApiResponse.ok(authService.loginByPassword(request));
    }

    @PostMapping("/login/sms")
    public ApiResponse<PortalDtos.TokenPair> loginBySms(@RequestBody PortalDtos.SmsLoginRequest request) {
        return ApiResponse.ok(authService.loginBySms(request));
    }

    @PostMapping("/reset/verify")
    public ApiResponse<PortalDtos.ResetVerifyResponse> verifyReset(
            @RequestBody PortalDtos.ResetVerifyRequest request) {
        return ApiResponse.ok(authService.verifyResetCode(request));
    }

    @PostMapping("/reset")
    public ApiResponse<Void> reset(@RequestBody PortalDtos.ResetRequest request) {
        authService.resetPassword(request);
        return ApiResponse.ok();
    }

    @PostMapping("/refresh")
    public ApiResponse<PortalDtos.TokenPair> refresh(HttpServletRequest request) {
        return ApiResponse.ok(authService.refresh(request.getHeader(SecurityConstants.HEADER_REFRESH_TOKEN)));
    }

    @PostMapping("/logout")
    public ApiResponse<Void> logout(HttpServletRequest request) {
        authService.logout(request.getHeader(SecurityConstants.HEADER_AUTHORIZATION),
                request.getHeader(SecurityConstants.HEADER_REFRESH_TOKEN));
        return ApiResponse.ok();
    }
}
