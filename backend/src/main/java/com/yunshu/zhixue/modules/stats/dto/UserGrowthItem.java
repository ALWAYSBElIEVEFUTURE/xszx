package com.yunshu.zhixue.modules.stats.dto;

/**
 * 用户增长趋势单日数据（A-D02），date 为 Asia/Shanghai 日期。
 */
public record UserGrowthItem(String date, long count) {
}
