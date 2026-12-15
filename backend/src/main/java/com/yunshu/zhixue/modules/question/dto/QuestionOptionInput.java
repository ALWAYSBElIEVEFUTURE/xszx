package com.yunshu.zhixue.modules.question.dto;

/**
 * 新增 / 编辑题目的选项项（有序数组，按顺序落库 option_key = A、B、C…）。
 */
public class QuestionOptionInput {

    private String content;

    private Boolean correct;

    public String getContent() {
        return content;
    }

    public void setContent(String content) {
        this.content = content;
    }

    public Boolean getCorrect() {
        return correct;
    }

    public void setCorrect(Boolean correct) {
        this.correct = correct;
    }
}
