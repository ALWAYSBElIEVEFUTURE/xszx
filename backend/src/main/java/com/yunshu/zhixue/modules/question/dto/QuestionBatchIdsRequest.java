package com.yunshu.zhixue.modules.question.dto;

import jakarta.validation.constraints.NotEmpty;

import java.util.List;

/**
 * 题目批量删除请求（A-Q11）。
 */
public class QuestionBatchIdsRequest {

    @NotEmpty(message = "请选择题目")
    private List<Long> ids;

    public List<Long> getIds() {
        return ids;
    }

    public void setIds(List<Long> ids) {
        this.ids = ids;
    }
}
