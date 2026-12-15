package com.yunshu.zhixue.modules.system.service;

import com.yunshu.zhixue.modules.question.service.QuestionTodoService;
import com.yunshu.zhixue.modules.system.dto.TodoItem;
import com.yunshu.zhixue.modules.system.dto.TodoOverview;
import com.yunshu.zhixue.security.LoginUser;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * 管理后台顶栏“业务待办提醒”聚合服务：
 * 按当前管理员权限聚合各业务模块的待办数量，不新建通知表，全部实时查库。
 */
@Service
public class TodoNotificationService {

    private final QuestionTodoService questionTodoService;

    public TodoNotificationService(QuestionTodoService questionTodoService) {
        this.questionTodoService = questionTodoService;
    }

    public TodoOverview getTodos(LoginUser loginUser) {
        List<TodoItem> items = new ArrayList<>();

        // 待审核题目：具备题库查看权限的管理员可见
        if (loginUser.hasPermission("question:view")) {
            long pendingQuestionCount = questionTodoService.countPendingAudit();
            if (pendingQuestionCount > 0) {
                items.add(new TodoItem(
                        "question_audit",
                        "待审核题目",
                        "有 " + pendingQuestionCount + " 道题目等待审核",
                        pendingQuestionCount,
                        "/questions?status=3"
                ));
            }
        }

        long total = items.stream().mapToLong(TodoItem::count).sum();
        return new TodoOverview(total, items);
    }
}
