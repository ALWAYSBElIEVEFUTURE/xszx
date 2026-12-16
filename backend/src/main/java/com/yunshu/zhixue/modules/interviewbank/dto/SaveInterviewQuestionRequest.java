package com.yunshu.zhixue.modules.interviewbank.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 面试题新增 / 编辑请求（A-I03 / A-I04）。
 */
public class SaveInterviewQuestionRequest {

    @NotNull(message = "请选择所属学科")
    private Long subjectId;

    @NotBlank(message = "题干不能为空")
    @Size(max = 2000, message = "题干不能超过2000个字符")
    private String content;

    @Size(max = 10000, message = "参考答案不能超过10000个字符")
    private String referenceAnswer;

    @Size(max = 50, message = "主题不能超过50个字符")
    private String topic;

    @Min(value = 1, message = "难度取值不合法")
    @Max(value = 3, message = "难度取值不合法")
    private Integer difficulty;

    @Size(max = 255, message = "标签不能超过255个字符")
    private String tags;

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
