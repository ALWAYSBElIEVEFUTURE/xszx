package com.yunshu.zhixue.modules.question.dto;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 题目详情（A-Q03）。
 */
public record QuestionDetailResponse(
        Long id,
        String content,
        Long stageId,
        String stageName,
        Long subjectId,
        String subjectName,
        Integer type,
        Integer difficulty,
        Integer status,
        String rejectReason,
        String answer,
        String analysis,
        String tags,
        List<QuestionOptionItem> options,
        long doneCount,
        long correctCount,
        long accuracyRate,
        LocalDateTime createdAt
) {
}
