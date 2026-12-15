package com.yunshu.zhixue.modules.course.dto;

/**
 * 课程批量导入确认结果（A-C07）。
 */
public record CourseImportConfirmResponse(
        int createCount,
        int updateCount,
        int totalCount
) {
}
