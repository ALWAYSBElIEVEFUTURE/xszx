package com.yunshu.zhixue.modules.interviewbank.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * 面试题 Excel 导入确认请求（A-I08）。
 */
public class InterviewImportConfirmRequest {

    @NotBlank(message = "预览令牌不能为空")
    private String previewToken;

    public String getPreviewToken() {
        return previewToken;
    }

    public void setPreviewToken(String previewToken) {
        this.previewToken = previewToken;
    }
}
