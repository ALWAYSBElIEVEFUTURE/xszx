package com.yunshu.zhixue.modules.route.controller.admin;

import com.yunshu.zhixue.common.response.ApiResponse;
import com.yunshu.zhixue.common.util.WebUtils;
import com.yunshu.zhixue.modules.route.dto.AddRouteCoursesResponse;
import com.yunshu.zhixue.modules.route.dto.RouteCourseCandidatesResponse;
import com.yunshu.zhixue.modules.route.dto.RouteCourseIdsRequest;
import com.yunshu.zhixue.modules.route.dto.RouteCreatedResponse;
import com.yunshu.zhixue.modules.route.dto.RouteDetailResponse;
import com.yunshu.zhixue.modules.route.dto.RouteListItem;
import com.yunshu.zhixue.modules.route.dto.RouteStatusRequest;
import com.yunshu.zhixue.modules.route.dto.RouteSubjectOption;
import com.yunshu.zhixue.modules.route.dto.SaveRouteRequest;
import com.yunshu.zhixue.modules.route.service.RouteAdminService;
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
 * 管理端学习路线接口（A-R01 ~ A-R11）。
 */
@RestController
@RequestMapping("/api/admin/v1/routes")
public class RouteController {

    private final RouteAdminService routeAdminService;

    public RouteController(RouteAdminService routeAdminService) {
        this.routeAdminService = routeAdminService;
    }

    /** A-R01 路线卡片列表（全量） */
    @GetMapping
    @RequirePermission("route:view")
    public ApiResponse<List<RouteListItem>> list() {
        return ApiResponse.ok(routeAdminService.listRoutes());
    }

    /** A-R10 学科字典 */
    @GetMapping("/subject-options")
    @RequirePermission("route:view")
    public ApiResponse<List<RouteSubjectOption>> subjectOptions() {
        return ApiResponse.ok(routeAdminService.listSubjectOptions());
    }

    /** A-R02 新建路线基本信息 */
    @PostMapping
    @RequirePermission("route:add")
    public ApiResponse<RouteCreatedResponse> create(@Valid @RequestBody SaveRouteRequest request,
                                                    HttpServletRequest servletRequest) {
        return ApiResponse.ok(routeAdminService.createRoute(request,
                WebUtils.getClientIp(servletRequest)));
    }

    /** A-R03 编辑路线基本信息 */
    @PutMapping("/{id:\\d+}")
    @RequirePermission("route:edit")
    public ApiResponse<Void> update(@PathVariable("id") Long id,
                                    @Valid @RequestBody SaveRouteRequest request,
                                    HttpServletRequest servletRequest) {
        routeAdminService.updateRoute(id, request, WebUtils.getClientIp(servletRequest));
        return ApiResponse.ok();
    }

    /** A-R04 启用 / 禁用路线 */
    @PutMapping("/{id:\\d+}/status")
    @RequirePermission("route:edit")
    public ApiResponse<Void> updateStatus(@PathVariable("id") Long id,
                                          @Valid @RequestBody RouteStatusRequest request,
                                          HttpServletRequest servletRequest) {
        routeAdminService.updateStatus(id, request, WebUtils.getClientIp(servletRequest));
        return ApiResponse.ok();
    }

    /** A-R05 删除路线 */
    @DeleteMapping("/{id:\\d+}")
    @RequirePermission("route:delete")
    public ApiResponse<Void> delete(@PathVariable("id") Long id,
                                    HttpServletRequest servletRequest) {
        routeAdminService.deleteRoute(id, WebUtils.getClientIp(servletRequest));
        return ApiResponse.ok();
    }

    /** A-R06 路线详情 + 课程列表 */
    @GetMapping("/{id:\\d+}/detail")
    @RequirePermission("route:view")
    public ApiResponse<RouteDetailResponse> detail(@PathVariable("id") Long id) {
        return ApiResponse.ok(routeAdminService.getDetail(id));
    }

    /** A-R07 从课程库批量添加课程 */
    @PostMapping("/{id:\\d+}/courses")
    @RequirePermission("route:edit")
    public ApiResponse<AddRouteCoursesResponse> addCourses(@PathVariable("id") Long id,
                                                           @Valid @RequestBody RouteCourseIdsRequest request,
                                                           HttpServletRequest servletRequest) {
        return ApiResponse.ok(routeAdminService.addCourses(id, request,
                WebUtils.getClientIp(servletRequest)));
    }

    /** A-R08 从路线移除课程 */
    @DeleteMapping("/{id:\\d+}/courses/{courseId:\\d+}")
    @RequirePermission("route:edit")
    public ApiResponse<Void> removeCourse(@PathVariable("id") Long id,
                                          @PathVariable("courseId") Long courseId,
                                          HttpServletRequest servletRequest) {
        routeAdminService.removeCourse(id, courseId, WebUtils.getClientIp(servletRequest));
        return ApiResponse.ok();
    }

    /** A-R09 学习顺序重排 */
    @PutMapping("/{id:\\d+}/courses/sort")
    @RequirePermission("route:edit")
    public ApiResponse<Void> sortCourses(@PathVariable("id") Long id,
                                         @Valid @RequestBody RouteCourseIdsRequest request,
                                         HttpServletRequest servletRequest) {
        routeAdminService.sortCourses(id, request, WebUtils.getClientIp(servletRequest));
        return ApiResponse.ok();
    }

    /** A-R11 候选课程（新建路线未落库时传 id=0 + subjectId） */
    @GetMapping("/{id:\\d+}/course-candidates")
    @RequirePermission("route:view")
    public ApiResponse<RouteCourseCandidatesResponse> courseCandidates(
            @PathVariable("id") Long id,
            @RequestParam(value = "subjectId", required = false) Long subjectId,
            @RequestParam(value = "keyword", required = false) String keyword) {
        return ApiResponse.ok(routeAdminService.courseCandidates(id, subjectId, keyword));
    }
}
