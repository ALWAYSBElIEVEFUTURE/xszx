package com.yunshu.zhixue.modules.question.mapper;

import org.apache.ibatis.annotations.Select;

/**
 * 题库待办统计查询。
 */
public interface QuestionTodoMapper {

    /**
     * 待审核题目数量（status = 3 待审核，排除逻辑删除）。
     */
    @Select("SELECT COUNT(*) FROM question WHERE delete_flag = 0 AND status = 3")
    long countPendingAudit();
}
