package com.yunshu.zhixue.modules.route.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yunshu.zhixue.modules.route.dto.RouteCourseViewRow;
import com.yunshu.zhixue.modules.route.entity.RouteCourse;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

/**
 * 路线-课程关联 Mapper。
 * uk_route_course 不含 delete_flag，增减按行翻转 delete_flag。
 */
public interface RouteCourseMapper extends BaseMapper<RouteCourse> {

    /** 路线全部关联行（含逻辑删除），用于差量翻转 */
    @Select("SELECT id, route_id, course_id, sort_order, delete_flag FROM route_course WHERE route_id = #{routeId}")
    List<RouteCourse> selectAllByRouteIdIncludingDeleted(@Param("routeId") Long routeId);

    /** 按路线 + 课程查询关联行（含逻辑删除） */
    @Select("SELECT id, route_id, course_id, sort_order, delete_flag FROM route_course " +
            "WHERE route_id = #{routeId} AND course_id = #{courseId}")
    RouteCourse selectByRouteAndCourseIncludingDeleted(@Param("routeId") Long routeId,
                                                       @Param("courseId") Long courseId);

    /** 按行翻转逻辑删除标记 */
    @Update("UPDATE route_course SET delete_flag = #{deleteFlag}, updated_at = UTC_TIMESTAMP() WHERE id = #{id}")
    int updateDeleteFlag(@Param("id") Long id, @Param("deleteFlag") int deleteFlag);

    /** 按主键更新排序号 */
    @Update("UPDATE route_course SET sort_order = #{sortOrder}, updated_at = UTC_TIMESTAMP() WHERE id = #{id}")
    int updateSortOrderById(@Param("id") Long id, @Param("sortOrder") int sortOrder);

    /** 按路线 + 课程更新排序号（仅生效关联） */
    @Update("UPDATE route_course SET sort_order = #{sortOrder}, updated_at = UTC_TIMESTAMP() " +
            "WHERE route_id = #{routeId} AND course_id = #{courseId} AND delete_flag = 0")
    int updateSortOrder(@Param("routeId") Long routeId,
                        @Param("courseId") Long courseId,
                        @Param("sortOrder") int sortOrder);

    /** 级联逻辑删除路线下全部生效关联 */
    @Update("UPDATE route_course SET delete_flag = 1, updated_at = UTC_TIMESTAMP() " +
            "WHERE route_id = #{routeId} AND delete_flag = 0")
    int deactivateByRouteId(@Param("routeId") Long routeId);

    /** 路线当前生效关联的最大排序号 */
    @Select("SELECT COALESCE(MAX(sort_order), 0) FROM route_course WHERE route_id = #{routeId} AND delete_flag = 0")
    int selectMaxSortOrder(@Param("routeId") Long routeId);

    /** 路线当前生效关联的课程 ID */
    @Select("SELECT course_id FROM route_course WHERE route_id = #{routeId} AND delete_flag = 0")
    List<Long> selectActiveCourseIdsByRouteId(@Param("routeId") Long routeId);

    /** 全部路线的生效关联课程（JOIN 未删除课程），用于卡片列表批量统计 */
    @Select("SELECT rc.route_id, rc.course_id, rc.sort_order, c.name, c.bvid, c.duration_minutes " +
            "FROM route_course rc JOIN course c ON c.id = rc.course_id AND c.delete_flag = 0 " +
            "WHERE rc.delete_flag = 0 " +
            "ORDER BY rc.route_id ASC, rc.sort_order ASC, rc.course_id ASC")
    List<RouteCourseViewRow> selectAllActiveCourseRows();

    /** 单条路线的生效关联课程（JOIN 未删除课程），按学习顺序排序 */
    @Select("SELECT rc.route_id, rc.course_id, rc.sort_order, c.name, c.bvid, c.duration_minutes " +
            "FROM route_course rc JOIN course c ON c.id = rc.course_id AND c.delete_flag = 0 " +
            "WHERE rc.delete_flag = 0 AND rc.route_id = #{routeId} " +
            "ORDER BY rc.sort_order ASC, rc.course_id ASC")
    List<RouteCourseViewRow> selectActiveCourseRowsByRouteId(@Param("routeId") Long routeId);
}
