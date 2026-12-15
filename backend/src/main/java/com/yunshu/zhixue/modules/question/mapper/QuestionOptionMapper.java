package com.yunshu.zhixue.modules.question.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yunshu.zhixue.modules.question.entity.QuestionOption;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

/**
 * 题目选项 Mapper。
 * uk_question_option(question_id, option_key) 不含 delete_flag，编辑按 key 差量对齐并翻转 delete_flag。
 */
public interface QuestionOptionMapper extends BaseMapper<QuestionOption> {

    /** 查询题目全部选项（含逻辑删除），用于按 option_key 差量对齐 */
    @Select("SELECT id, question_id, option_key, option_text, is_correct, sort_order, delete_flag " +
            "FROM question_option WHERE question_id = #{questionId}")
    List<QuestionOption> selectAllByQuestionIdIncludingDeleted(@Param("questionId") Long questionId);

    /** 按主键更新选项行（显式写入 delete_flag） */
    @Update("UPDATE question_option SET option_text = #{optionText}, is_correct = #{isCorrect}, " +
            "sort_order = #{sortOrder}, delete_flag = #{deleteFlag}, updated_at = UTC_TIMESTAMP() " +
            "WHERE id = #{id}")
    int updateOptionRow(QuestionOption option);
}
