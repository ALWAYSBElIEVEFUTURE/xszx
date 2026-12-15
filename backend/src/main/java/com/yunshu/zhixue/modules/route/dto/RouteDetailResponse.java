package com.yunshu.zhixue.modules.route.dto;

import java.util.List;

/**
 * 学习路线详情（A-R06）。
 */
public record RouteDetailResponse(
        Long id,
        String name,
        String icon,
        Long subjectId,
        String subjectName,
        String targetEducation,
        String description,
        Integer status,
        String statusLabel,
        long courseCount,
        long totalDurationMinutes,
        List<RouteCoursePreviewItem> coursePreview,
        List<RouteCourseItem> courses
) {
}
