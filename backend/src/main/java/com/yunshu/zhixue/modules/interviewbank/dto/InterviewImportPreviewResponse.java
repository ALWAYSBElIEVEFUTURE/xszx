package com.yunshu.zhixue.modules.interviewbank.dto;

import java.util.List;

/**
 * 面试题 Excel 导入预览结果（A-I07）。
 */
public record InterviewImportPreviewResponse(
        String previewToken,
        String fileName,
        long fileSize,
        int totalCount,
        List<InterviewImportSubjectSummary> subjectSummary,
        int warningCount,
        List<InterviewImportWarning> warnings,
        List<InterviewImportPreviewRow> rows
) {
}
