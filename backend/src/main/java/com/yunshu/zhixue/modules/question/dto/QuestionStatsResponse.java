package com.yunshu.zhixue.modules.question.dto;

import java.util.List;

/**
 * 题库管理统计卡与阶段字典（A-Q01）。
 */
public record QuestionStatsResponse(
        long totalCount,
        long publishedCount,
        long pendingCount,
        long singleCount,
        long multipleCount,
        long judgeCount,
        long shortCount,
        List<QuestionStageGroup> stages
) {
}
