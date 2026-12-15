package com.yunshu.zhixue.modules.route.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yunshu.zhixue.modules.route.entity.LearningRoute;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

/**
 * 学习路线 Mapper。
 */
public interface LearningRouteMapper extends BaseMapper<LearningRoute> {

    /**
     * 编辑路线基本信息（全量覆盖，显式写入可空列）。
     */
    @Update("UPDATE learning_route SET name = #{name}, subject_id = #{subjectId}, status = #{status}, " +
            "icon = #{icon}, target_education = #{targetEducation}, description = #{description}, " +
            "updated_at = UTC_TIMESTAMP() WHERE id = #{id} AND delete_flag = 0")
    int updateRouteFields(LearningRoute route);

    /** 启用 / 禁用路线 */
    @Update("UPDATE learning_route SET status = #{status}, updated_at = UTC_TIMESTAMP() " +
            "WHERE id = #{id} AND delete_flag = 0")
    int updateStatus(@Param("id") Long id, @Param("status") int status);
}
