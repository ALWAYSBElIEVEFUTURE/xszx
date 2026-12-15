package com.yunshu.zhixue.modules.question.dto;

/**
 * 题目详情选项项（A-Q03）。
 */
public record QuestionOptionItem(
        String optionKey,
        String content,
        boolean correct,
        Integer sortOrder
) {
}
