package com.yunshu.zhixue.modules.course.dto;

/**
 * 课程导入预览行（A-C06）。
 * status：create 新增 / update 覆盖更新 / warning 警告（仍会导入，原因见 reason）。
 */
public record CourseImportRowPreview(
        int row,
        String name,
        String subjectText,
        Integer durationMinutes,
        Integer source,
        String sourceLabel,
        String bvid,
        String coverUrl,
        String link,
        String status,
        String reason
) {
}
