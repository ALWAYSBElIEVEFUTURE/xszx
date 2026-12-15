package com.yunshu.zhixue.modules.route.dto;

/**
 * 路线详情课程项（A-R06，扁平有序）。
 */
public record RouteCourseItem(
        Long courseId,
        String name,
        String bvid,
        Integer durationMinutes,
        Integer sortOrder
) {
}
