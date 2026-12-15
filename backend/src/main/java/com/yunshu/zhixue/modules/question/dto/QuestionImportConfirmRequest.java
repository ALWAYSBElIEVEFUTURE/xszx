package com.yunshu.zhixue.modules.question.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * 题目批量导入确认请求（A-Q13）。
 */
public class QuestionImportConfirmRequest {

    @NotBlank(message = "预览令牌不能为空")
    private String previewToken;

    public String getPreviewToken() {
        return previewToken;
    }

    public void setPreviewToken(String previewToken) {
        this.previewToken = previewToken;
    }
}
