package com.yunshu.zhixue.modules.portal.controller;

import com.yunshu.zhixue.common.response.ApiResponse;
import com.yunshu.zhixue.modules.portal.dto.PortalDtos;
import com.yunshu.zhixue.modules.portal.service.PortalContentService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 学员端学习路线接口（P-R01 ~ P-R03）。
 */
@RestController
@RequestMapping("/api/portal/v1")
public class PortalRouteController {

    private final PortalContentService contentService;

    public PortalRouteController(PortalContentService contentService) {
        this.contentService = contentService;
    }

    @GetMapping("/routes")
    public ApiResponse<List<Map<String, Object>>> listRoutes() {
        return ApiResponse.ok(contentService.listRoutes());
    }

    @GetMapping("/routes/{id}")
    public ApiResponse<Map<String, Object>> routeDetail(@PathVariable("id") Long id) {
        return ApiResponse.ok(contentService.routeDetail(id));
    }

    @PostMapping("/route-courses/{id}/complete")
    public ApiResponse<Map<String, Object>> completeCourse(
            @PathVariable("id") Long routeCourseId,
            @RequestBody PortalDtos.RouteCompleteRequest request) {
        return ApiResponse.ok(contentService.completeRouteCourse(routeCourseId,
                request == null ? null : request.courseId()));
    }
}
