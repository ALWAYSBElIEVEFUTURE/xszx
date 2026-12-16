package com.yunshu.zhixue.modules.interviewbank.dto;

import java.time.LocalDateTime;

/**
 * 面试题详情（A-I02）。
 */
public record InterviewQuestionDetailResponse(
        Long id,
        Long subjectId,
        String subjectName,
        String content,
        String referenceAnswer,
        String topic,
        Integer difficulty,
        String tags,
        Integer sourceType,
        String sourceDocName,
        Integer sourceSeq,
        Integer status,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
}
