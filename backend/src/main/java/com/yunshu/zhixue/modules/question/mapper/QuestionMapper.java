package com.yunshu.zhixue.modules.question.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yunshu.zhixue.modules.question.dto.QuestionAnswerStatsRow;
import com.yunshu.zhixue.modules.question.dto.QuestionStatsRow;
import com.yunshu.zhixue.modules.question.entity.Question;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/**
 * 题库题目 Mapper。
 */
public interface QuestionMapper extends BaseMapper<Question> {

    /** A-Q01 统计卡计数（只排除逻辑删除） */
    @Select("SELECT COUNT(*) AS total_count, " +
            "COALESCE(SUM(CASE WHEN status = 1 THEN 1 ELSE 0 END), 0) AS published_count, " +
            "COALESCE(SUM(CASE WHEN status = 3 THEN 1 ELSE 0 END), 0) AS pending_count, " +
            "COALESCE(SUM(CASE WHEN type = 1 THEN 1 ELSE 0 END), 0) AS single_count, " +
            "COALESCE(SUM(CASE WHEN type = 2 THEN 1 ELSE 0 END), 0) AS multiple_count, " +
            "COALESCE(SUM(CASE WHEN type = 3 THEN 1 ELSE 0 END), 0) AS judge_count, " +
            "COALESCE(SUM(CASE WHEN type = 4 THEN 1 ELSE 0 END), 0) AS short_count " +
            "FROM question WHERE delete_flag = 0")
    QuestionStatsRow selectQuestionStats();

    /** A-Q03 答题统计（practice_record 未删除明细） */
    @Select("SELECT COUNT(*) AS done_count, " +
            "COALESCE(SUM(CASE WHEN is_correct = 1 THEN 1 ELSE 0 END), 0) AS correct_count " +
            "FROM practice_record WHERE delete_flag = 0 AND question_id = #{questionId}")
    QuestionAnswerStatsRow selectAnswerStats(@Param("questionId") Long questionId);

    /** 编辑题目字段（全量覆盖，显式写入可空列；状态与驳回原因由状态流转逻辑给出） */
    @Update("UPDATE question SET stage_id = #{stageId}, type = #{type}, difficulty = #{difficulty}, " +
            "content = #{content}, answer = #{answer}, analysis = #{analysis}, tags = #{tags}, " +
            "status = #{status}, reject_reason = #{rejectReason}, updated_at = UTC_TIMESTAMP() " +
            "WHERE id = #{id} AND delete_flag = 0")
    int updateQuestionFields(Question question);

    /** 状态流转 / 审核：更新状态与驳回原因 */
    @Update("UPDATE question SET status = #{status}, reject_reason = #{rejectReason}, " +
            "updated_at = UTC_TIMESTAMP() WHERE id = #{id} AND delete_flag = 0")
    int updateStatusAndReason(@Param("id") Long id,
                              @Param("status") int status,
                              @Param("rejectReason") String rejectReason);
}
