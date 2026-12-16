package com.yunshu.zhixue.modules.portal.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yunshu.zhixue.modules.portal.entity.RouteCourseCompletion;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;
import java.util.List;

public interface RouteCourseCompletionMapper extends BaseMapper<RouteCourseCompletion> {

    @Select("SELECT * FROM route_course_completion WHERE student_id = #{studentId} " +
            "AND route_course_id = #{routeCourseId} LIMIT 1")
    RouteCourseCompletion selectIncludingDeleted(@Param("studentId") Long studentId,
                                                 @Param("routeCourseId") Long routeCourseId);

    @Update("UPDATE route_course_completion SET delete_flag = 0, completed_at = #{completedAt}, " +
            "updated_at = UTC_TIMESTAMP() WHERE id = #{id}")
    int restoreCompletion(@Param("id") Long id, @Param("completedAt") LocalDateTime completedAt);

    @Select("SELECT route_course_id FROM route_course_completion " +
            "WHERE student_id = #{studentId} AND delete_flag = 0")
    List<Long> selectCompletedRouteCourseIds(@Param("studentId") Long studentId);
}
