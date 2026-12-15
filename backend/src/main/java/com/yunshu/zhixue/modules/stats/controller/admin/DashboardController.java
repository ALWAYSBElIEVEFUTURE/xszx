package com.yunshu.zhixue.modules.stats.controller.admin;

import com.yunshu.zhixue.common.response.ApiResponse;
import com.yunshu.zhixue.common.response.PageResult;
import com.yunshu.zhixue.modules.stats.dto.DashboardOverview;
import com.yunshu.zhixue.modules.stats.dto.QuestionDistributionItem;
import com.yunshu.zhixue.modules.stats.dto.RecentActivityItem;
import com.yunshu.zhixue.modules.stats.dto.UserGrowthItem;
import com.yunshu.zhixue.modules.stats.service.StatsService;
import com.yunshu.zhixue.security.RequirePermission;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 管理端数据看板接口（A-D01 ~ A-D04），需要 dashboard:view 权限。
 */
@RestController
@RequestMapping("/api/admin/v1/dashboard")
@RequirePermission("dashboard:view")
public class DashboardController {

    private final StatsService statsService;

    public DashboardController(StatsService statsService) {
        this.statsService = statsService;
    }

    /** A-D01 统计卡 4 项（带趋势），缓存 5 分钟 */
    @GetMapping("/overview")
    public ApiResponse<DashboardOverview> overview() {
        return ApiResponse.ok(statsService.getOverview());
    }

    /** A-D02 用户增长趋势（range=7|30|90 天，日粒度），缓存 5 分钟 */
    @GetMapping("/user-growth")
    public ApiResponse<List<UserGrowthItem>> userGrowth(@RequestParam(value = "range", defaultValue = "7") int range) {
        return ApiResponse.ok(statsService.getUserGrowth(range));
    }

    /** A-D03 题目学科分布，缓存 5 分钟 */
    @GetMapping("/question-distribution")
    public ApiResponse<List<QuestionDistributionItem>> questionDistribution() {
        return ApiResponse.ok(statsService.getQuestionDistribution());
    }

    /** A-D04 最近活动（来自 operation_log，不缓存） */
    @GetMapping("/recent-activities")
    public ApiResponse<PageResult<RecentActivityItem>> recentActivities(
            @RequestParam(value = "page", defaultValue = "1") int page,
            @RequestParam(value = "pageSize", defaultValue = "10") int pageSize) {
        return ApiResponse.ok(statsService.getRecentActivities(page, pageSize));
    }
}
