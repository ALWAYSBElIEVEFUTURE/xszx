package com.yunshu.zhixue.modules.course.dto;

import java.util.List;

/**
 * 课程批量导入预览结果（A-C06）。
 */
public record CourseImportPreviewResponse(
        String previewToken,
        String fileName,
        long fileSize,
        int totalCount,
        int createCount,
        int updateCount,
        int warningCount,
        int referencedCourseCount,
        int referencedRouteCount,
        List<CourseImportRowPreview> rows,
        List<CourseImportWarning> warnings
) {
}
