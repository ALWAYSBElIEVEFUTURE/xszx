package com.yunshu.zhixue.modules.portal.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yunshu.zhixue.modules.portal.entity.PracticeRecord;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;
import java.util.Map;

public interface PracticeRecordMapper extends BaseMapper<PracticeRecord> {

    @Select("SELECT COUNT(DISTINCT DATE(DATE_ADD(practiced_at, INTERVAL 8 HOUR))) " +
            "FROM practice_record WHERE delete_flag = 0 AND student_id = #{studentId}")
    long countStudyDays(@Param("studentId") Long studentId);

    @Select("SELECT CAST(COALESCE(ROUND(SUM(CASE WHEN is_correct = 1 THEN 1 ELSE 0 END) * 100.0 / " +
            "NULLIF(COUNT(*), 0)), 0) AS SIGNED) FROM practice_record " +
            "WHERE delete_flag = 0 AND student_id = #{studentId}")
    int selectAccuracyRate(@Param("studentId") Long studentId);

    @Select("SELECT DATE(DATE_ADD(practiced_at, INTERVAL 8 HOUR)) AS day, COUNT(*) AS total " +
            "FROM practice_record WHERE delete_flag = 0 AND student_id = #{studentId} " +
            "AND practiced_at >= DATE_SUB(UTC_TIMESTAMP(), INTERVAL 8 DAY) " +
            "GROUP BY DATE(DATE_ADD(practiced_at, INTERVAL 8 HOUR))")
    List<Map<String, Object>> selectDailyCounts(@Param("studentId") Long studentId);

    @Select("SELECT DATE(DATE_ADD(practiced_at, INTERVAL 8 HOUR)) AS day, COUNT(*) AS total " +
            "FROM practice_record WHERE delete_flag = 0 AND student_id = #{studentId} " +
            "GROUP BY DATE(DATE_ADD(practiced_at, INTERVAL 8 HOUR)) ORDER BY day DESC")
    List<Map<String, Object>> selectAllDailyCounts(@Param("studentId") Long studentId);

    @Select("SELECT COUNT(*) FROM practice_record WHERE delete_flag = 0 AND question_id = #{questionId}")
    long countByQuestion(@Param("questionId") Long questionId);

    @Select("SELECT COUNT(*) FROM practice_record WHERE delete_flag = 0 AND question_id = #{questionId} " +
            "AND is_correct = 1")
    long countCorrectByQuestion(@Param("questionId") Long questionId);

    @Select("SELECT COALESCE(SUM(is_correct = 1), 0) FROM practice_record " +
            "WHERE delete_flag = 0 AND student_id = #{studentId} AND question_id = #{questionId}")
    long countStudentCorrect(@Param("studentId") Long studentId, @Param("questionId") Long questionId);

    @Select("SELECT COUNT(*) FROM practice_record " +
            "WHERE delete_flag = 0 AND student_id = #{studentId} AND question_id = #{questionId}")
    long countStudentDone(@Param("studentId") Long studentId, @Param("questionId") Long questionId);
}
