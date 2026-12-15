package com.yunshu.zhixue.modules.question.dto;

import java.time.LocalDateTime;

/**
 * 题库列表行（A-Q02，不包含答题统计）。
 */
public record QuestionListItem(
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
        String tags,
        LocalDateTime createdAt
) {
}
