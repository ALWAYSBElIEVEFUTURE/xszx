package com.yunshu.zhixue.modules.interviewbank.dto;

/**
 * 面试题导入预览：按学科汇总的题目数。
 */
public record InterviewImportSubjectSummary(Long subjectId, String subjectName, int count) {
}
