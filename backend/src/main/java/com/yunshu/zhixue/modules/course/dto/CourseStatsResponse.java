package com.yunshu.zhixue.modules.course.dto;

import java.util.List;

/**
 * 课程库统计卡（A-C01）：课程总数 / 总时长（小时）/ 关联学科数，附学科字典。
 */
public record CourseStatsResponse(
        long totalCourses,
        long totalDurationHours,
        long subjectCount,
        List<SubjectOption> subjects
) {
}
