package com.yunshu.zhixue.modules.question.dto;

import java.util.List;

/**
 * 题目批量导入预览结果（A-Q12）。
 */
public record QuestionImportPreviewResponse(
        String previewToken,
        String fileName,
        long fileSize,
        int totalCount,
        int validCount,
        int warningCount,
        List<QuestionImportWarning> warnings
) {
}
