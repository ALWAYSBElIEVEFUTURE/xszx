package com.yunshu.zhixue.modules.subject.dto;

import java.util.List;

/**
 * 学科卡片项（A-S02）。
 */
public record SubjectCardItem(
        Long id,
        String name,
        String icon,
        String description,
        String themeColor,
        Integer sortOrder,
        long courseCount,
        long routeCount,
        long questionCount,
        List<StageItem> stages
) {
}
