package com.yunshu.zhixue.modules.route.dto;

/**
 * 路线候选课程项（A-R11）。
 */
public record RouteCandidateCourse(
        Long courseId,
        String name,
        String bvid,
        Integer durationMinutes,
        boolean added
) {
}
