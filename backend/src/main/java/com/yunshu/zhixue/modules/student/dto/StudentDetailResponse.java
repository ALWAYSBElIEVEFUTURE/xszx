package com.yunshu.zhixue.modules.student.dto;

import java.time.LocalDateTime;

/**
 * 学员详情 + 学习统计（A-U06）。
 */
public record StudentDetailResponse(
        Long id,
        String nickname,
        String avatar,
        String mobile,
        String email,
        Integer gender,
        LocalDateTime createdAt,
        LocalDateTime lastLoginAt,
        Integer status,
        long studyDays,
        long courseCount,
        long practiceCount,
        long accuracyRate,
        long interviewCount
) {
}
