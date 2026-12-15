package com.yunshu.zhixue.modules.student.dto;

import java.time.LocalDateTime;

/**
 * 学员管理列表行（A-U01）。
 */
public record StudentListItem(
        Long id,
        String nickname,
        String avatar,
        String mobile,
        LocalDateTime createdAt,
        LocalDateTime lastLoginAt,
        Integer status,
        long studyDays,
        long practiceCount,
        long interviewCount
) {
}
