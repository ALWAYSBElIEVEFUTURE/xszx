package com.yunshu.zhixue.modules.system.dto;

import java.util.List;

/**
 * 管理后台顶栏待办提醒汇总：total 为角标显示数量，items 为待办明细。
 */
public record TodoOverview(long total, List<TodoItem> items) {
}
