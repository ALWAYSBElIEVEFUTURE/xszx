package com.yunshu.zhixue.modules.system.dto;

import java.time.LocalDateTime;

/**
 * 用户详情中的最近操作记录（A-M08）。
 */
public record UserRecentOperation(
        Long id,
        String action,
        String targetType,
        String targetName,
        LocalDateTime createdAt
) {
}
