package com.yunshu.zhixue.modules.question.dto;

/**
 * 题目导入缓存选项（压缩后 option_key 从 A 起连续）。
 */
public class QuestionImportCacheOption {

    private String optionKey;
    private String content;
    private boolean correct;
    private int sortOrder;

    public String getOptionKey() {
        return optionKey;
    }

    public void setOptionKey(String optionKey) {
        this.optionKey = optionKey;
    }

    public String getContent() {
        return content;
    }

    public void setContent(String content) {
        this.content = content;
    }

    public boolean isCorrect() {
        return correct;
    }

    public void setCorrect(boolean correct) {
        this.correct = correct;
    }

    public int getSortOrder() {
        return sortOrder;
    }

    public void setSortOrder(int sortOrder) {
        this.sortOrder = sortOrder;
    }
}
