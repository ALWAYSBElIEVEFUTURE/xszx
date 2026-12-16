package com.yunshu.zhixue.modules.interviewbank.dto;

/**
 * 面试题导入预览缓存行（已通过校验的归一化数据）。
 */
public class InterviewImportCacheRow {

    /** 题在 Excel 中的数据行序号（表头不计、从 1 开始） */
    private int sourceSeq;

    private Long subjectId;

    private String content;

    private String referenceAnswer;

    private String topic;

    private Integer difficulty;

    private String tags;

    public int getSourceSeq() {
        return sourceSeq;
    }

    public void setSourceSeq(int sourceSeq) {
        this.sourceSeq = sourceSeq;
    }

    public Long getSubjectId() {
        return subjectId;
    }

    public void setSubjectId(Long subjectId) {
        this.subjectId = subjectId;
    }

    public String getContent() {
        return content;
    }

    public void setContent(String content) {
        this.content = content;
    }

    public String getReferenceAnswer() {
        return referenceAnswer;
    }

    public void setReferenceAnswer(String referenceAnswer) {
        this.referenceAnswer = referenceAnswer;
    }

    public String getTopic() {
        return topic;
    }

    public void setTopic(String topic) {
        this.topic = topic;
    }

    public Integer getDifficulty() {
        return difficulty;
    }

    public void setDifficulty(Integer difficulty) {
        this.difficulty = difficulty;
    }

    public String getTags() {
        return tags;
    }

    public void setTags(String tags) {
        this.tags = tags;
    }
}
