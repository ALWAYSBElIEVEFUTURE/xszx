package com.yunshu.zhixue.modules.question.dto;

import java.util.List;

/**
 * 题库阶段字典分组：按学科分组的未删除阶段（A-Q01）。
 */
public record QuestionStageGroup(
        Long subjectId,
        String subjectName,
        List<QuestionStageOption> stages
) {
}
