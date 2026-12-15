package com.yunshu.zhixue.modules.course.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yunshu.zhixue.modules.course.entity.CourseSubject;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

/**
 * 课程-学科关联 Mapper。
 * uk_course_subject 不含 delete_flag，增减按行翻转 delete_flag（与 route_course 口径一致）。
 */
public interface CourseSubjectMapper extends BaseMapper<CourseSubject> {

    /** 查询课程全部关联行（含逻辑删除），用于差量翻转 */
    @Select("SELECT id, course_id, subject_id, delete_flag FROM course_subject WHERE course_id = #{courseId}")
    List<CourseSubject> selectAllByCourseIdIncludingDeleted(@Param("courseId") Long courseId);

    /** 按行设置逻辑删除标记 */
    @Update("UPDATE course_subject SET delete_flag = #{deleteFlag}, updated_at = UTC_TIMESTAMP() WHERE id = #{id}")
    int updateDeleteFlag(@Param("id") Long id, @Param("deleteFlag") int deleteFlag);

    /** 逻辑删除课程时停用其全部关联学科 */
    @Update("UPDATE course_subject SET delete_flag = 1, updated_at = UTC_TIMESTAMP() " +
            "WHERE course_id = #{courseId} AND delete_flag = 0")
    int deactivateByCourseId(@Param("courseId") Long courseId);

    /** 关联了指定学科的未删除课程 ID（A-R11 路线候选课程「本学科课程」宽口径） */
    @Select("SELECT DISTINCT course_id FROM course_subject " +
            "WHERE subject_id = #{subjectId} AND delete_flag = 0")
    List<Long> selectActiveCourseIdsBySubjectId(@Param("subjectId") Long subjectId);
}
