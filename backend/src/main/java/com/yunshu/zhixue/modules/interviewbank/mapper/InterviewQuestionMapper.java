package com.yunshu.zhixue.modules.interviewbank.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yunshu.zhixue.modules.interviewbank.entity.InterviewQuestion;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

/**
 * 面试题库 Mapper。
 */
public interface InterviewQuestionMapper extends BaseMapper<InterviewQuestion> {

    /** 编辑题目字段（全量覆盖，显式写入可空列；来源字段与状态保持不变） */
    @Update("UPDATE interview_question SET subject_id = #{subjectId}, content = #{content}, " +
            "reference_answer = #{referenceAnswer}, topic = #{topic}, difficulty = #{difficulty}, " +
            "tags = #{tags}, updated_at = UTC_TIMESTAMP() WHERE id = #{id} AND delete_flag = 0")
    int updateInterviewQuestionFields(InterviewQuestion question);
}
