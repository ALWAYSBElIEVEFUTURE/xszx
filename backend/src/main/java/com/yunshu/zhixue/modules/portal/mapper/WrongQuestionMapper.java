package com.yunshu.zhixue.modules.portal.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yunshu.zhixue.modules.portal.entity.WrongQuestion;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;

public interface WrongQuestionMapper extends BaseMapper<WrongQuestion> {

    @Select("SELECT * FROM wrong_question WHERE student_id = #{studentId} AND question_id = #{questionId} LIMIT 1")
    WrongQuestion selectIncludingDeleted(@Param("studentId") Long studentId,
                                         @Param("questionId") Long questionId);

    @Update("UPDATE wrong_question SET delete_flag = 0, error_count = error_count + 1, " +
            "corrected_count = 0, status = 1, last_wrong_at = #{wrongAt}, last_answer = #{answer}, " +
            "updated_at = UTC_TIMESTAMP() WHERE id = #{id}")
    int updateWrongAgain(@Param("id") Long id,
                         @Param("wrongAt") LocalDateTime wrongAt,
                         @Param("answer") String answer);

    @Update("UPDATE wrong_question SET corrected_count = corrected_count + 1, " +
            "status = CASE WHEN corrected_count + 1 >= 3 THEN 2 ELSE status END, " +
            "updated_at = UTC_TIMESTAMP() WHERE id = #{id} AND delete_flag = 0")
    int updateCorrected(@Param("id") Long id);
}
