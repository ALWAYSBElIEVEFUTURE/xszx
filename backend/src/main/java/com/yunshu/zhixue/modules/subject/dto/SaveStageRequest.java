package com.yunshu.zhixue.modules.subject.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 新增 / 编辑阶段请求（A-S07 / A-S08）。
 */
public class SaveStageRequest {

    @NotBlank(message = "阶段名称不能为空")
    @Size(max = 50, message = "阶段名称不能超过50个字符")
    private String name;

    @Size(max = 50, message = "阶段图标不能超过50个字符")
    private String icon;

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

    public Integer getSortOrder() {
        return sortOrder;
    }

    public void setSortOrder(Integer sortOrder) {
        this.sortOrder = sortOrder;
    }
}
