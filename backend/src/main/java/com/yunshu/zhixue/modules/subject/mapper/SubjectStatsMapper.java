package com.yunshu.zhixue.modules.subject.mapper;

import com.yunshu.zhixue.modules.subject.dto.IdCountRow;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 学科管理聚合查询（只读；计数为宽口径，仅排除逻辑删除记录，不按状态过滤）。
 */
public interface SubjectStatsMapper {

    /** 各阶段下未删除题目数 */
    @Select("SELECT stage_id AS id, COUNT(*) AS total FROM question WHERE delete_flag = 0 GROUP BY stage_id")
    List<IdCountRow> countQuestionsByStage();

    /** 全部未删除题目数（统计卡「题目总数」） */
    @Select("SELECT COUNT(*) FROM question WHERE delete_flag = 0")
    long countAllQuestions();

    /** 单个阶段下未删除题目数 */
    @Select("SELECT COUNT(*) FROM question WHERE delete_flag = 0 AND stage_id = #{stageId}")
    long countQuestionsByStageId(@Param("stageId") Long stageId);

    /** 单个学科下全部未删除题目数（经未删除阶段归属） */
    @Select("SELECT COUNT(*) FROM question q " +
            "JOIN stage st ON st.id = q.stage_id AND st.delete_flag = 0 " +
            "WHERE q.delete_flag = 0 AND st.subject_id = #{subjectId}")
    long countQuestionsBySubjectId(@Param("subjectId") Long subjectId);

    /** 各学科关联课程数（主学科或 course_subject 额外学科，去重计数） */
    @Select("SELECT s.id AS id, COUNT(DISTINCT c.id) AS total " +
            "FROM subject s " +
            "JOIN course c ON c.delete_flag = 0 AND (" +
            "  c.subject_id = s.id OR EXISTS (" +
            "    SELECT 1 FROM course_subject cs " +
            "    WHERE cs.course_id = c.id AND cs.subject_id = s.id AND cs.delete_flag = 0" +
            "  )" +
            ") " +
            "WHERE s.delete_flag = 0 " +
            "GROUP BY s.id")
    List<IdCountRow> countCoursesBySubject();

    /** 单个学科关联课程数（主学科或 course_subject 额外学科，去重计数） */
    @Select("SELECT COUNT(*) FROM course c WHERE c.delete_flag = 0 AND (" +
            "c.subject_id = #{subjectId} OR EXISTS (" +
            "  SELECT 1 FROM course_subject cs " +
            "  WHERE cs.course_id = c.id AND cs.subject_id = #{subjectId} AND cs.delete_flag = 0" +
            "))")
    long countCoursesBySubjectId(@Param("subjectId") Long subjectId);

    /** 各学科下未删除学习路线数 */
    @Select("SELECT subject_id AS id, COUNT(*) AS total FROM learning_route " +
            "WHERE delete_flag = 0 GROUP BY subject_id")
    List<IdCountRow> countRoutesBySubject();

    /** 单个学科下未删除学习路线数 */
    @Select("SELECT COUNT(*) FROM learning_route WHERE delete_flag = 0 AND subject_id = #{subjectId}")
    long countRoutesBySubjectId(@Param("subjectId") Long subjectId);
}
