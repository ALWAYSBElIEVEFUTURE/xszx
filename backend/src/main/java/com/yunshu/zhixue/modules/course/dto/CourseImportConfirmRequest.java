package com.yunshu.zhixue.modules.course.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * 课程批量导入确认请求（A-C07）。
 */
public class CourseImportConfirmRequest {

    @NotBlank(message = "预览令牌不能为空")
    private String previewToken;

    public String getPreviewToken() {
        return previewToken;
    }

    public void setPreviewToken(String previewToken) {
        this.previewToken = previewToken;
    }
}
