package com.yunshu.zhixue.modules.subject.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yunshu.zhixue.modules.subject.entity.Subject;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 学科 Mapper。
 */
public interface SubjectMapper extends BaseMapper<Subject> {

    /** 学科名称占用统计（含逻辑删除记录，唯一键不剔除已删除行） */
    @Select("SELECT COUNT(*) FROM subject WHERE name = #{name}")
    long countByNameIncludingDeleted(@Param("name") String name);

    /** 编辑时排除自身的学科名称占用统计（含逻辑删除记录） */
    @Select("SELECT COUNT(*) FROM subject WHERE name = #{name} AND id <> #{excludeId}")
    long countByNameIncludingDeletedExcludingId(@Param("name") String name,
                                                  @Param("excludeId") Long excludeId);
}
