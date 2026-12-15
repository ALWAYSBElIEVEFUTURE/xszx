package com.yunshu.zhixue.modules.question.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;

import java.util.List;

/**
 * 题目批量上架 / 下架请求（A-Q10）。
 */
public class QuestionBatchStatusRequest {

    @NotEmpty(message = "请选择题目")
    private List<Long> ids;

    @NotBlank(message = "操作类型不能为空")
    @Pattern(regexp = "on|off", message = "操作类型只能为 on 或 off")
    private String action;

    public List<Long> getIds() {
        return ids;
    }

    public void setIds(List<Long> ids) {
        this.ids = ids;
    }

    public String getAction() {
        return action;
    }

    public void setAction(String action) {
        this.action = action;
    }
}
