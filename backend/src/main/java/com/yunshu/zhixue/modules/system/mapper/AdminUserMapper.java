package com.yunshu.zhixue.modules.system.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yunshu.zhixue.modules.system.entity.AdminUser;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 后台用户 Mapper。
 */
public interface AdminUserMapper extends BaseMapper<AdminUser> {

    /** 用户名占用统计（含逻辑删除记录，唯一键占位口径） */
    @Select("SELECT COUNT(*) FROM admin_user WHERE username = #{username}")
    long countByUsernameIncludingDeleted(@Param("username") String username);

    /** 手机号占用统计（含逻辑删除记录） */
    @Select("SELECT COUNT(*) FROM admin_user WHERE mobile = #{mobile}")
    long countByMobileIncludingDeleted(@Param("mobile") String mobile);
}
