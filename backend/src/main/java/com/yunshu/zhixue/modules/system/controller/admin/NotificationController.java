package com.yunshu.zhixue.modules.system.controller.admin;

import com.yunshu.zhixue.common.response.ApiResponse;
import com.yunshu.zhixue.modules.system.dto.TodoOverview;
import com.yunshu.zhixue.modules.system.service.TodoNotificationService;
import com.yunshu.zhixue.security.SecurityUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 管理后台顶栏业务待办提醒接口（通知铃铛），登录即可访问，明细按当前管理员权限过滤。
 */
@RestController
@RequestMapping("/api/admin/v1/notifications")
public class NotificationController {

    private final TodoNotificationService todoNotificationService;

    public NotificationController(TodoNotificationService todoNotificationService) {
        this.todoNotificationService = todoNotificationService;
    }

    /** 当前管理员的业务待办汇总（总数量 + 明细列表） */
    @GetMapping("/todos")
    public ApiResponse<TodoOverview> todos() {
        return ApiResponse.ok(todoNotificationService.getTodos(SecurityUtils.getCurrentUser()));
    }
}
