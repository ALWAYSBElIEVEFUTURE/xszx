package com.yunshu.zhixue.modules.route.dto;

import java.util.List;

/**
 * 路线候选课程分组（A-R11）：本学科课程（mainSubject=true）与其他学科课程按主学科分组。
 */
public record RouteCandidateGroup(
        Long subjectId,
        String subjectName,
        boolean mainSubject,
        List<RouteCandidateCourse> courses
) {
}
