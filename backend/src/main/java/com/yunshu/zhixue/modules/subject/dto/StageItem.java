package com.yunshu.zhixue.modules.subject.dto;

/**
 * 学科卡片内的阶段项（A-S02，管理端返回全部未删除阶段）。
 */
public record StageItem(
        Long id,
        String name,
        String icon,
        Integer sortOrder,
        Integer status,
        long questionCount
) {
}
