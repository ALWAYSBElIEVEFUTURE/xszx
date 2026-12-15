package com.yunshu.zhixue.modules.route.dto;

/**
 * 路线卡片课程预览项（前 4 门，A-R01）。
 */
public record RouteCoursePreviewItem(
        Long courseId,
        String name,
        String bvid,
        Integer durationMinutes
) {
}
