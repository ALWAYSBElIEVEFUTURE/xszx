package com.yunshu.zhixue.modules.portal.controller;

import com.yunshu.zhixue.common.response.ApiResponse;
import com.yunshu.zhixue.modules.portal.dto.PortalDtos;
import com.yunshu.zhixue.modules.portal.service.PortalProfileService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.Map;

/**
 * 学员端个人中心接口（P-M01 ~ P-M05）。
 */
@RestController
@RequestMapping("/api/portal/v1")
public class PortalProfileController {

    private final PortalProfileService profileService;

    public PortalProfileController(PortalProfileService profileService) {
        this.profileService = profileService;
    }

    @GetMapping("/profile")
    public ApiResponse<Map<String, Object>> getProfile() {
        return ApiResponse.ok(profileService.getProfile());
    }

    @PutMapping("/profile")
    public ApiResponse<Map<String, Object>> updateProfile(
            @RequestBody PortalDtos.ProfileUpdateRequest request) {
        return ApiResponse.ok(profileService.updateProfile(request));
    }

    @PutMapping("/profile/password")
    public ApiResponse<Void> updatePassword(
            @RequestBody PortalDtos.PasswordUpdateRequest request) {
        profileService.updatePassword(request);
        return ApiResponse.ok();
    }

    @PostMapping("/profile/guide")
    public ApiResponse<Void> finishGuide() {
        profileService.finishGuide();
        return ApiResponse.ok();
    }

    @PostMapping("/files/avatar")
    public ApiResponse<Map<String, Object>> uploadAvatar(
            @RequestParam(value = "file", required = false) MultipartFile file) {
        return ApiResponse.ok(profileService.uploadAvatar(file));
    }
}
