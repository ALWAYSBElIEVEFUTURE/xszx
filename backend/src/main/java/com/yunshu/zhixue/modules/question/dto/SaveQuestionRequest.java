package com.yunshu.zhixue.modules.question.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * 新增 / 编辑题目请求（A-Q04 / A-Q05）。
 */
public class SaveQuestionRequest {

    @NotNull(message = "请选择阶段")
    private Long stageId;

    @NotNull(message = "请选择题型")
    @Min(value = 1, message = "题型取值不合法")
    @Max(value = 4, message = "题型取值不合法")
    private Integer type;

    @NotNull(message = "请选择难度")
    @Min(value = 1, message = "难度取值不合法")
    @Max(value = 3, message = "难度取值不合法")
    private Integer difficulty;

    @NotBlank(message = "请输入题目内容")
    @Size(max = 2000, message = "题目内容不能超过2000个字符")
    private String content;

    @Size(max = 255, message = "标签不能超过255个字符")
    private String tags;

    private String answer;

    @Size(max = 10000, message = "解析不能超过10000个字符")
    private String analysis;

    private List<QuestionOptionInput> options;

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

    public String getTags() {
        return tags;
    }

    public void setTags(String tags) {
        this.tags = tags;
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

    public List<QuestionOptionInput> getOptions() {
        return options;
    }

    public void setOptions(List<QuestionOptionInput> options) {
        this.options = options;
    }
}
