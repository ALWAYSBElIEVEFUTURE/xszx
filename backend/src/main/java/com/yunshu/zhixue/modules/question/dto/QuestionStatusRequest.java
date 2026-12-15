package com.yunshu.zhixue.modules.question.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/**
 * 题目上架 / 下架请求（A-Q08）。
 */
public class QuestionStatusRequest {

    @NotBlank(message = "操作类型不能为空")
    @Pattern(regexp = "on|off", message = "操作类型只能为 on 或 off")
    private String action;

    public String getAction() {
        return action;
    }

    public void setAction(String action) {
        this.action = action;
    }
}
