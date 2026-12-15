package com.yunshu.zhixue.modules.system.controller.admin;

import com.yunshu.zhixue.common.response.ApiResponse;
import com.yunshu.zhixue.modules.system.service.AdminFileService;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * 管理端文件上传接口（A-F01），登录即可访问。
 */
@RestController
@RequestMapping("/api/admin/v1/files")
public class AdminFileController {

    private final AdminFileService adminFileService;

    public AdminFileController(AdminFileService adminFileService) {
        this.adminFileService = adminFileService;
    }

    @PostMapping("/image")
    public ApiResponse<FileUrlResponse> uploadImage(@RequestParam("file") MultipartFile file) {
        return ApiResponse.ok(new FileUrlResponse(adminFileService.uploadImage(file)));
    }

    public record FileUrlResponse(String url) {
    }
}
