package com.yunshu.zhixue.modules.student.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yunshu.zhixue.modules.student.dto.StudentCountRow;
import com.yunshu.zhixue.modules.student.dto.StudentDetailStudyRow;
import com.yunshu.zhixue.modules.student.dto.StudentInterviewRow;
import com.yunshu.zhixue.modules.student.dto.StudentStudyAggRow;
import com.yunshu.zhixue.modules.student.entity.Student;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

/**
 * 学员 Mapper（列表聚合统计 + 状态维护 + 面试记录查询）。
 */
public interface StudentMapper extends BaseMapper<Student> {

    /** 当前页学员学习统计批量聚合（学习天数按 Asia/Shanghai 日界去重） */
    @Select("<script>" +
            "SELECT student_id, " +
            "COUNT(DISTINCT DATE(DATE_ADD(practiced_at, INTERVAL 8 HOUR))) AS study_days, " +
            "COUNT(*) AS practice_count, " +
            "CAST(COALESCE(ROUND(SUM(CASE WHEN is_correct = 1 THEN 1 ELSE 0 END) * 100.0 / " +
            "NULLIF(COUNT(*), 0)), 0) AS SIGNED) AS accuracy_rate " +
            "FROM practice_record WHERE delete_flag = 0 AND student_id IN " +
            "<foreach collection='studentIds' item='id' open='(' separator=',' close=')'>#{id}</foreach> " +
            "GROUP BY student_id" +
            "</script>")
    List<StudentStudyAggRow> aggregateStudyByStudentIds(@Param("studentIds") List<Long> studentIds);

    /** 当前页学员面试次数批量聚合 */
    @Select("<script>" +
            "SELECT student_id, COUNT(*) AS total FROM interview_record " +
            "WHERE delete_flag = 0 AND student_id IN " +
            "<foreach collection='studentIds' item='id' open='(' separator=',' close=')'>#{id}</foreach> " +
            "GROUP BY student_id" +
            "</script>")
    List<StudentCountRow> countInterviewsByStudentIds(@Param("studentIds") List<Long> studentIds);

    /** 单个学员学习统计（学习天数 / 刷题总数 / 整数百分比正确率） */
    @Select("SELECT COUNT(DISTINCT DATE(DATE_ADD(practiced_at, INTERVAL 8 HOUR))) AS study_days, " +
            "COUNT(*) AS practice_count, " +
            "CAST(COALESCE(ROUND(SUM(CASE WHEN is_correct = 1 THEN 1 ELSE 0 END) * 100.0 / " +
            "NULLIF(COUNT(*), 0)), 0) AS SIGNED) AS accuracy_rate " +
            "FROM practice_record WHERE delete_flag = 0 AND student_id = #{studentId}")
    StudentDetailStudyRow selectStudyStats(@Param("studentId") Long studentId);

    /** 已学课程数（route_course_completion） */
    @Select("SELECT COUNT(*) FROM route_course_completion WHERE delete_flag = 0 AND student_id = #{studentId}")
    long countCompletedCourses(@Param("studentId") Long studentId);

    /** AI 面试次数（interview_record） */
    @Select("SELECT COUNT(*) FROM interview_record WHERE delete_flag = 0 AND student_id = #{studentId}")
    long countInterviews(@Param("studentId") Long studentId);

    /** 学员 AI 面试记录（分页，按完成时间倒序） */
    @Select("SELECT ir.id, ir.completed_at, s.name AS subject_name, ir.difficulty, " +
            "ir.question_count, ir.overall_score " +
            "FROM interview_record ir LEFT JOIN subject s ON s.id = ir.subject_id " +
            "WHERE ir.delete_flag = 0 AND ir.student_id = #{studentId} " +
            "ORDER BY ir.completed_at DESC, ir.id DESC LIMIT #{offset}, #{size}")
    List<StudentInterviewRow> selectInterviews(@Param("studentId") Long studentId,
                                               @Param("offset") long offset,
                                               @Param("size") int size);

    /** 启用 / 禁用学员 */
    @Update("UPDATE student SET status = #{status}, updated_at = UTC_TIMESTAMP() " +
            "WHERE id = #{id} AND delete_flag = 0")
    int updateStatus(@Param("id") Long id, @Param("status") int status);
}
