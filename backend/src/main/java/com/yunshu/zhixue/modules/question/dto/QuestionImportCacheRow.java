package com.yunshu.zhixue.modules.question.dto;

import java.util.ArrayList;
import java.util.List;

/**
 * 题目导入缓存行（已通过校验、待确认入库）。
 */
public class QuestionImportCacheRow {

    private int rowNumber;
    private Long subjectId;
    private String stageName;
    private Long stageId;
    private Integer type;
    private Integer difficulty;
    private String content;
    private String answer;
    private String analysis;
    private String tags;
    private List<QuestionImportCacheOption> options = new ArrayList<>();

    public int getRowNumber() {
        return rowNumber;
    }

    public void setRowNumber(int rowNumber) {
        this.rowNumber = rowNumber;
    }

    public Long getSubjectId() {
        return subjectId;
    }

    public void setSubjectId(Long subjectId) {
        this.subjectId = subjectId;
    }

    public String getStageName() {
        return stageName;
    }

    public void setStageName(String stageName) {
        this.stageName = stageName;
    }

    public Long getStageId() {
        return stageId;
    }

    public void setStageId(Long stageId) {
        this.stageId = stageId;
    }

    public Integer getType() {
        return type;
    }

    public void setType(Integer type) {
        this.type = type;
    }

    public Integer getDifficulty() {
        return difficulty;
    }

    public void setDifficulty(Integer difficulty) {
        this.difficulty = difficulty;
    }

    public String getContent() {
        return content;
    }

    public void setContent(String content) {
        this.content = content;
    }

    public String getAnswer() {
        return answer;
    }

    public void setAnswer(String answer) {
        this.answer = answer;
    }

    public String getAnalysis() {
        return analysis;
    }

    public void setAnalysis(String analysis) {
        this.analysis = analysis;
    }

    public String getTags() {
        return tags;
    }

    public void setTags(String tags) {
        this.tags = tags;
    }

    public List<QuestionImportCacheOption> getOptions() {
        return options;
    }

    public void setOptions(List<QuestionImportCacheOption> options) {
        this.options = options == null ? new ArrayList<>() : options;
    }
}
