package com.yunshu.zhixue.modules.question.dto;

/**
 * 题目答题统计查询行（A-Q03）。
 */
public class QuestionAnswerStatsRow {

    private Long doneCount;
    private Long correctCount;

    public Long getDoneCount() {
        return doneCount;
    }

    public void setDoneCount(Long doneCount) {
        this.doneCount = doneCount;
    }

    public Long getCorrectCount() {
        return correctCount;
    }

    public void setCorrectCount(Long correctCount) {
        this.correctCount = correctCount;
    }
}
