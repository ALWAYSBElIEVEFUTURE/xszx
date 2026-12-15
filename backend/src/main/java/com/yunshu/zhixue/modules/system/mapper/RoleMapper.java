package com.yunshu.zhixue.modules.system.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yunshu.zhixue.modules.system.entity.Role;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 角色 Mapper。
 */
public interface RoleMapper extends BaseMapper<Role> {

    /** 角色编码占用统计（含逻辑删除记录） */
    @Select("SELECT COUNT(*) FROM role WHERE code = #{code}")
    long countByCodeIncludingDeleted(@Param("code") String code);
}
