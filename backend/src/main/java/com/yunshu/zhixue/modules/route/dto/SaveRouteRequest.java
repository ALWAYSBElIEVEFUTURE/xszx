package com.yunshu.zhixue.modules.route.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 新建 / 编辑学习路线基本信息请求（A-R02 / A-R03）。
 */
public class SaveRouteRequest {

    @NotBlank(message = "路线名称不能为空")
    @Size(max = 100, message = "路线名称不能超过100个字符")
    private String name;

    @NotNull(message = "请选择关联学科")
    private Long subjectId;

    @Size(max = 100, message = "适合学历不能超过100个字符")
    private String targetEducation;

    @Size(max = 50, message = "路线图标不能超过50个字符")
    private String icon;

    @Size(max = 1000, message = "路线描述不能超过1000个字符")
    private String description;

    @Min(value = 0, message = "状态取值不合法")
    @Max(value = 1, message = "状态取值不合法")
    private Integer status;

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public Long getSubjectId() {
        return subjectId;
    }

    public void setSubjectId(Long subjectId) {
        this.subjectId = subjectId;
    }

    public String getTargetEducation() {
        return targetEducation;
    }

    public void setTargetEducation(String targetEducation) {
        this.targetEducation = targetEducation;
    }

    public String getIcon() {
        return icon;
    }

    public void setIcon(String icon) {
        this.icon = icon;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public Integer getStatus() {
        return status;
    }

    public void setStatus(Integer status) {
        this.status = status;
    }
}
