package com.yunshu.zhixue.modules.course.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yunshu.zhixue.modules.course.entity.Course;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

/**
 * 课程库 Mapper。
 */
public interface CourseMapper extends BaseMapper<Course> {

    /** 未删除课程总数 */
    @Select("SELECT COUNT(*) FROM course WHERE delete_flag = 0")
    long countActiveCourses();

    /** 未删除课程总时长（分钟） */
    @Select("SELECT COALESCE(SUM(duration_minutes), 0) FROM course WHERE delete_flag = 0")
    long sumActiveDurationMinutes();

    /** 关联学科数（至少被一门未删除课程关联的未删除学科；「其他学科」即主学科为空不计入） */
    @Select("SELECT COUNT(DISTINCT t.sid) FROM (" +
            "  SELECT c.subject_id AS sid FROM course c " +
            "  WHERE c.delete_flag = 0 AND c.subject_id IS NOT NULL " +
            "  UNION " +
            "  SELECT cs.subject_id AS sid FROM course_subject cs " +
            "  JOIN course c ON c.id = cs.course_id AND c.delete_flag = 0 " +
            "  WHERE cs.delete_flag = 0" +
            ") t JOIN subject s ON s.id = t.sid AND s.delete_flag = 0")
    long countRelatedSubjects();

    /** BV号占用统计（含逻辑删除记录，唯一键不剔除已删除行） */
    @Select("<script>SELECT COUNT(*) FROM course WHERE bvid = #{bvid}" +
            "<if test='excludeId != null'> AND id &lt;&gt; #{excludeId}</if></script>")
    long countByBvidIncludingDeleted(@Param("bvid") String bvid, @Param("excludeId") Long excludeId);

    /** 当前最大导入排序号（仅未删除课程） */
    @Select("SELECT COALESCE(MAX(sort_order), 0) FROM course WHERE delete_flag = 0")
    int selectMaxSortOrder();

    /** 导入匹配用：全部未删除课程的轻量字段 */
    @Select("SELECT id, name, source, bvid FROM course WHERE delete_flag = 0 ORDER BY id ASC")
    List<Course> selectAllActiveForImport();

    /** 全部已占用 BV号（含逻辑删除课程），用于判断被已删除课程占用的 BV号 */
    @Select("SELECT bvid FROM course WHERE bvid IS NOT NULL")
    List<String> selectAllBvidsIncludingDeleted();

    /**
     * 编辑课程字段（显式写入可空列，空值即清空；不改 sort_order）。
     */
    @Update("UPDATE course SET name = #{name}, cover_url = #{coverUrl}, " +
            "duration_minutes = #{durationMinutes}, source = #{source}, link = #{link}, " +
            "bvid = #{bvid}, subject_id = #{subjectId}, updated_at = UTC_TIMESTAMP() " +
            "WHERE id = #{id} AND delete_flag = 0")
    int updateCourseFields(Course course);

    /**
     * 导入覆盖更新课程字段（显式写入可空列，并按 Excel 行序重排 sort_order）。
     */
    @Update("UPDATE course SET name = #{name}, cover_url = #{coverUrl}, " +
            "duration_minutes = #{durationMinutes}, source = #{source}, link = #{link}, " +
            "bvid = #{bvid}, subject_id = #{subjectId}, sort_order = #{sortOrder}, " +
            "updated_at = UTC_TIMESTAMP() WHERE id = #{id} AND delete_flag = 0")
    int updateCourseFieldsWithSort(Course course);

    /** 课程被未删除学习路线引用的路线 ID 列表（去重） */
    @Select("<script>SELECT DISTINCT rc.route_id FROM route_course rc " +
            "JOIN learning_route lr ON lr.id = rc.route_id AND lr.delete_flag = 0 " +
            "WHERE rc.delete_flag = 0 AND rc.course_id IN " +
            "<foreach collection='courseIds' item='id' open='(' separator=',' close=')'>#{id}</foreach>" +
            "</script>")
    List<Long> selectReferencedRouteIds(@Param("courseIds") List<Long> courseIds);

    /** 被未删除学习路线引用的课程 ID 列表（去重） */
    @Select("<script>SELECT DISTINCT rc.course_id FROM route_course rc " +
            "JOIN learning_route lr ON lr.id = rc.route_id AND lr.delete_flag = 0 " +
            "WHERE rc.delete_flag = 0 AND rc.course_id IN " +
            "<foreach collection='courseIds' item='id' open='(' separator=',' close=')'>#{id}</foreach>" +
            "</script>")
    List<Long> selectReferencedCourseIds(@Param("courseIds") List<Long> courseIds);
}
