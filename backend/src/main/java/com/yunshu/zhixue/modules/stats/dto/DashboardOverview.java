package com.yunshu.zhixue.modules.stats.dto;

/**
 * 数据看板统计卡（A-D01）。
 * 趋势口径：学科/题目新增与 AI 面试次数按 Asia/Shanghai 自然日统计今日新增；
 * 注册用户趋势为今日累计注册数较昨日累计注册数的环比增长率（百分比，保留 1 位小数）。
 */
public record DashboardOverview(
        long subjectCount,
        long subjectNewCount,
        long questionCount,
        long questionNewCount,
        long studentCount,
        double studentGrowthRate,
        long interviewCount,
        long interviewTodayCount
) {
}
