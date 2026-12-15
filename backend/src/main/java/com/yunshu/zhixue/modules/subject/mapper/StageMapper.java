package com.yunshu.zhixue.modules.subject.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yunshu.zhixue.modules.subject.entity.Stage;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/**
 * 阶段 Mapper。
 */
public interface StageMapper extends BaseMapper<Stage> {

    /** 同学科内阶段名占用统计（含逻辑删除记录） */
    @Select("SELECT COUNT(*) FROM stage WHERE subject_id = #{subjectId} AND name = #{name}")
    long countBySubjectAndNameIncludingDeleted(@Param("subjectId") Long subjectId,
                                               @Param("name") String name);

    /** 编辑时排除自身的同学科阶段名占用统计（含逻辑删除记录） */
    @Select("SELECT COUNT(*) FROM stage WHERE subject_id = #{subjectId} AND name = #{name} AND id <> #{excludeId}")
    long countBySubjectAndNameIncludingDeletedExcludingId(@Param("subjectId") Long subjectId,
                                                         @Param("name") String name,
                                                         @Param("excludeId") Long excludeId);

    /** 按学科 + 阶段名查询阶段（含逻辑删除记录，供导入自动建阶段时规避唯一键冲突） */
    @Select("SELECT id, subject_id, name, icon, sort_order, status, delete_flag FROM stage " +
            "WHERE subject_id = #{subjectId} AND name = #{name}")
    Stage selectBySubjectAndNameIncludingDeleted(@Param("subjectId") Long subjectId,
                                                 @Param("name") String name);

    /** 学科下未删除阶段的最大排序号 */
    @Select("SELECT COALESCE(MAX(sort_order), 0) FROM stage " +
            "WHERE subject_id = #{subjectId} AND delete_flag = 0")
    int selectMaxSortOrder(@Param("subjectId") Long subjectId);

    /** 恢复被逻辑删除的阶段（导入自动创建阶段命中已删除同名记录时复用） */
    @Update("UPDATE stage SET delete_flag = 0, icon = #{icon}, sort_order = #{sortOrder}, " +
            "status = 1, updated_at = UTC_TIMESTAMP() WHERE id = #{id}")
    int restoreStage(@Param("id") Long id, @Param("icon") String icon, @Param("sortOrder") int sortOrder);
}
