package com.yunshu.zhixue.modules.system.dto;

/**
 * 管理后台顶栏待办事项单项（通知铃铛）。
 */
public record TodoItem(
        String type,
        String title,
        String description,
        long count,
        String path
) {
}
