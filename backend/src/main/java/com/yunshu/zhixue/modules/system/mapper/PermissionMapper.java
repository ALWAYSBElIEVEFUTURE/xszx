package com.yunshu.zhixue.modules.system.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yunshu.zhixue.modules.system.entity.Permission;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 权限 Mapper：权限树查询与角色叶子权限码查询。
 */
public interface PermissionMapper extends BaseMapper<Permission> {

    /**
     * 查询角色拥有的叶子权限码（permission.type = 2）。
     */
    @Select("SELECT DISTINCT p.code FROM permission p " +
            "INNER JOIN role_permission rp ON rp.permission_id = p.id " +
            "WHERE rp.role_id = #{roleId} AND p.type = 2 AND p.delete_flag = 0")
    List<String> selectLeafCodesByRoleId(@Param("roleId") Long roleId);

    /**
     * 查询全部叶子权限码（超级管理员使用）。
     */
    @Select("SELECT code FROM permission WHERE type = 2 AND delete_flag = 0")
    List<String> selectAllLeafCodes();

    /**
     * 查询角色拥有的叶子权限明细（含 id / 名称 / 所属组），供角色权限树回显使用。
     */
    @Select("SELECT p.id, p.parent_id, p.name, p.code, p.type, p.sort_order " +
            "FROM permission p INNER JOIN role_permission rp ON rp.permission_id = p.id " +
            "WHERE rp.role_id = #{roleId} AND p.type = 2 AND p.delete_flag = 0")
    List<Permission> selectLeafPermissionsByRoleId(@Param("roleId") Long roleId);
}
