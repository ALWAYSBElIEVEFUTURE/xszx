package com.yunshu.zhixue.modules.student.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 学员 AI 面试记录项（A-U07）。
 */
public record StudentInterviewItem(
        Long id,
        LocalDateTime completedAt,
        String subjectName,
        Integer difficulty,
        Integer questionCount,
        BigDecimal overallScore
) {
}
