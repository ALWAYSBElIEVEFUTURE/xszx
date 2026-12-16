package com.yunshu.zhixue.modules.portal.controller;

import com.yunshu.zhixue.common.response.ApiResponse;
import com.yunshu.zhixue.modules.portal.service.PortalContentService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 学员端首页接口（P-H01 ~ P-H03）。
 */
@RestController
@RequestMapping("/api/portal/v1/home")
public class PortalHomeController {

    private final PortalContentService contentService;

    public PortalHomeController(PortalContentService contentService) {
        this.contentService = contentService;
    }

    @GetMapping("/platform-stats")
    public ApiResponse<Map<String, Object>> platformStats() {
        return ApiResponse.ok(contentService.platformStats());
    }

    @GetMapping("/hot-stages")
    public ApiResponse<List<Map<String, Object>>> hotStages() {
        return ApiResponse.ok(contentService.hotStages());
    }

    @GetMapping("/learning-overview")
    public ApiResponse<Map<String, Object>> learningOverview() {
        return ApiResponse.ok(contentService.learningOverview());
    }
}
