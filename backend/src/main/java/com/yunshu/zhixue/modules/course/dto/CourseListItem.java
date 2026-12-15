package com.yunshu.zhixue.modules.course.dto;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 课程列表行（A-C02）。
 */
public record CourseListItem(
        Long id,
        String name,
        String bvid,
        String coverUrl,
        Integer durationMinutes,
        Integer source,
        String link,
        Long subjectId,
        List<Long> subjectIds,
        List<SubjectOption> subjects,
        Integer sortOrder,
        LocalDateTime createdAt
) {
}
