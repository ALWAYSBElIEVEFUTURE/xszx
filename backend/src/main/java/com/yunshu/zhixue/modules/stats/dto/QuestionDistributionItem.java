package com.yunshu.zhixue.modules.stats.dto;

/**
 * 题目学科分布（A-D03）：每个未删除学科的未删除题目数量。
 */
public record QuestionDistributionItem(
        Long subjectId,
        String subjectName,
        String icon,
        String themeColor,
        long questionCount
) {
}
