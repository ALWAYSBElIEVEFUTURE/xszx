package com.yunshu.zhixue.modules.route.dto;

import jakarta.validation.constraints.NotNull;

import java.util.List;

/**
 * 路线课程 ID 列表请求（A-R07 添加课程 / A-R09 学习顺序重排）。
 */
public class RouteCourseIdsRequest {

    @NotNull(message = "课程列表不能为空")
    private List<Long> courseIds;

    public List<Long> getCourseIds() {
        return courseIds;
    }

    public void setCourseIds(List<Long> courseIds) {
        this.courseIds = courseIds;
    }
}
