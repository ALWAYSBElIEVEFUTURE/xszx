package com.yunshu.zhixue.modules.question.dto;

import jakarta.validation.constraints.NotNull;

/**
 * 题目审核请求（A-Q07）。
 */
public class QuestionAuditRequest {

    @NotNull(message = "审核结果不能为空")
    private Boolean pass;

    private String rejectReason;

    public Boolean getPass() {
        return pass;
    }

    public void setPass(Boolean pass) {
        this.pass = pass;
    }

    public String getRejectReason() {
        return rejectReason;
    }

    public void setRejectReason(String rejectReason) {
        this.rejectReason = rejectReason;
    }
}
