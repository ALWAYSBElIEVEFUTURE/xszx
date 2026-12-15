package com.yunshu.zhixue.modules.route.dto;

import java.util.List;

/**
 * 学习路线卡片项（A-R01）。
 */
public record RouteListItem(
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
        List<RouteCoursePreviewItem> coursePreview
) {
}
