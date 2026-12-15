package com.yunshu.zhixue.modules.stats.mapper;

import com.yunshu.zhixue.modules.stats.dto.RecentActivityRow;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * 数据看板聚合查询（只读，统计口径：只排除逻辑删除记录）。
 */
public interface StatsMapper {

    @Select("SELECT COUNT(*) FROM subject WHERE delete_flag = 0")
    long countSubjects();

    @Select("SELECT COUNT(*) FROM subject WHERE delete_flag = 0 AND created_at >= #{start}")
    long countSubjectsCreatedSince(@Param("start") LocalDateTime start);

    @Select("SELECT COUNT(*) FROM question WHERE delete_flag = 0")
    long countQuestions();

    @Select("SELECT COUNT(*) FROM question WHERE delete_flag = 0 AND created_at >= #{start}")
    long countQuestionsCreatedSince(@Param("start") LocalDateTime start);

    @Select("SELECT COUNT(*) FROM student WHERE delete_flag = 0")
    long countStudents();

    @Select("SELECT COUNT(*) FROM student WHERE delete_flag = 0 AND created_at >= #{start}")
    long countStudentsCreatedSince(@Param("start") LocalDateTime start);

    @Select("SELECT COUNT(*) FROM interview_record WHERE delete_flag = 0")
    long countInterviews();

    @Select("SELECT COUNT(*) FROM interview_record WHERE delete_flag = 0 AND created_at >= #{start}")
    long countInterviewsCreatedSince(@Param("start") LocalDateTime start);

    /**
     * 按 Asia/Shanghai 自然日聚合每日新增注册用户。
     */
    @Select("SELECT DATE(DATE_ADD(created_at, INTERVAL 8 HOUR)) AS stat_day, COUNT(*) AS cnt " +
            "FROM student WHERE delete_flag = 0 AND created_at >= #{start} " +
            "GROUP BY DATE(DATE_ADD(created_at, INTERVAL 8 HOUR))")
    List<Map<String, Object>> selectDailyNewStudents(@Param("start") LocalDateTime start);

    /**
     * 各未删除学科的未删除题目数（含 0 题学科）。
     */
    @Select("SELECT s.id AS subject_id, s.name AS subject_name, s.icon, s.theme_color, " +
            "COUNT(q.id) AS question_count " +
            "FROM subject s " +
            "LEFT JOIN stage st ON st.subject_id = s.id AND st.delete_flag = 0 " +
            "LEFT JOIN question q ON q.stage_id = st.id AND q.delete_flag = 0 " +
            "WHERE s.delete_flag = 0 " +
            "GROUP BY s.id, s.name, s.icon, s.theme_color, s.sort_order " +
            "ORDER BY question_count DESC, s.sort_order ASC, s.id ASC")
    List<Map<String, Object>> selectQuestionDistribution();

    @Select("SELECT COUNT(*) FROM operation_log")
    long countOperationLogs();

    @Select("SELECT id, user_id, username, action, target_type, target_name, ip, created_at " +
            "FROM operation_log ORDER BY created_at DESC, id DESC LIMIT #{offset}, #{size}")
    List<RecentActivityRow> selectRecentActivities(@Param("offset") long offset, @Param("size") long size);
}
