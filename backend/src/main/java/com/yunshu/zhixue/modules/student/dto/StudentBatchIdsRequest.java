package com.yunshu.zhixue.modules.student.dto;

import jakarta.validation.constraints.NotEmpty;

import java.util.List;

/**
 * 学员批量删除请求（A-U05）。
 */
public class StudentBatchIdsRequest {

    @NotEmpty(message = "请选择学员")
    private List<Long> ids;

    public List<Long> getIds() {
        return ids;
    }

    public void setIds(List<Long> ids) {
        this.ids = ids;
    }
}
