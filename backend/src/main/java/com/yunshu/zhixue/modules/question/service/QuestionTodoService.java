package com.yunshu.zhixue.modules.question.service;

import com.yunshu.zhixue.modules.question.mapper.QuestionTodoMapper;
import org.springframework.stereotype.Service;

/**
 * 题库待办查询服务（对外暴露给系统通知聚合使用）。
 */
@Service
public class QuestionTodoService {

    private final QuestionTodoMapper questionTodoMapper;

    public QuestionTodoService(QuestionTodoMapper questionTodoMapper) {
        this.questionTodoMapper = questionTodoMapper;
    }

    /** 待审核题目数量 */
    public long countPendingAudit() {
        return questionTodoMapper.countPendingAudit();
    }
}
