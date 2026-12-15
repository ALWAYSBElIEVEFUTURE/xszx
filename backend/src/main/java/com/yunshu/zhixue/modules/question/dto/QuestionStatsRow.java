package com.yunshu.zhixue.modules.question.dto;

/**
 * 题库统计查询行（A-Q01）。
 */
public class QuestionStatsRow {

    private Long totalCount;
    private Long publishedCount;
    private Long pendingCount;
    private Long singleCount;
    private Long multipleCount;
    private Long judgeCount;
    private Long shortCount;

    public Long getTotalCount() {
        return totalCount;
    }

    public void setTotalCount(Long totalCount) {
        this.totalCount = totalCount;
    }

    public Long getPublishedCount() {
        return publishedCount;
    }

    public void setPublishedCount(Long publishedCount) {
        this.publishedCount = publishedCount;
    }

    public Long getPendingCount() {
        return pendingCount;
    }

    public void setPendingCount(Long pendingCount) {
        this.pendingCount = pendingCount;
    }

    public Long getSingleCount() {
        return singleCount;
    }

    public void setSingleCount(Long singleCount) {
        this.singleCount = singleCount;
    }

    public Long getMultipleCount() {
        return multipleCount;
    }

    public void setMultipleCount(Long multipleCount) {
        this.multipleCount = multipleCount;
    }

    public Long getJudgeCount() {
        return judgeCount;
    }

    public void setJudgeCount(Long judgeCount) {
        this.judgeCount = judgeCount;
    }

    public Long getShortCount() {
        return shortCount;
    }

    public void setShortCount(Long shortCount) {
        this.shortCount = shortCount;
    }
}
