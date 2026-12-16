package com.yunshu.zhixue.modules.interviewbank.dto;

/**
 * 面试题导入预览行（最多返回 200 行）。
 */
public record InterviewImportPreviewRow(
        int row,
        String subjectName,
        String content,
        String topic,
        Integer difficulty,
        String tags
) {
}
