package com.yunshu.zhixue.modules.subject.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 新增 / 编辑学科请求（A-S03 / A-S04）。
 */
public class SaveSubjectRequest {

    @NotBlank(message = "学科名称不能为空")
    @Size(max = 50, message = "学科名称不能超过50个字符")
    private String name;

    @NotBlank(message = "学科图标不能为空")
    @Size(max = 50, message = "学科图标不能超过50个字符")
    private String icon;

    @NotBlank(message = "学科描述不能为空")
    @Size(max = 255, message = "学科描述不能超过255个字符")
    private String description;

    @NotBlank(message = "主题颜色不能为空")
    @Size(max = 20, message = "主题颜色不能超过20个字符")
    @Pattern(regexp = "^#[0-9a-fA-F]{6}$", message = "主题颜色格式不正确")
    private String themeColor;

    @NotNull(message = "排序号不能为空")
    @Min(value = 1, message = "排序号范围为1-999")
    @Max(value = 999, message = "排序号范围为1-999")
    private Integer sortOrder;

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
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

    public String getThemeColor() {
        return themeColor;
    }

    public void setThemeColor(String themeColor) {
        this.themeColor = themeColor;
    }

    public Integer getSortOrder() {
        return sortOrder;
    }

    public void setSortOrder(Integer sortOrder) {
        this.sortOrder = sortOrder;
    }
}
