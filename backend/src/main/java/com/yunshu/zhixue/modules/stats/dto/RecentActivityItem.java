package com.yunshu.zhixue.modules.stats.dto;

import java.time.LocalDateTime;

/**
 * 最近活动（A-D04）：来自 operation_log，时间均为 UTC。
 */
public record RecentActivityItem(
        Long id,
        Long userId,
        String username,
        String action,
        String targetType,
        String targetName,
        String ip,
        LocalDateTime createdAt
) {
}
