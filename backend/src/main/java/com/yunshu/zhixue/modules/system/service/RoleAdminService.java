package com.yunshu.zhixue.modules.system.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.yunshu.zhixue.common.constant.SecurityConstants;
import com.yunshu.zhixue.common.exception.BizException;
import com.yunshu.zhixue.common.exception.ErrorCode;
import com.yunshu.zhixue.modules.system.dto.CreateRoleRequest;
import com.yunshu.zhixue.modules.system.dto.PermissionTreeGroup;
import com.yunshu.zhixue.modules.system.dto.PermissionTreeItem;
import com.yunshu.zhixue.modules.system.dto.RoleListItem;
import com.yunshu.zhixue.modules.system.dto.SaveRolePermissionsRequest;
import com.yunshu.zhixue.modules.system.entity.AdminUser;
import com.yunshu.zhixue.modules.system.entity.Permission;
import com.yunshu.zhixue.modules.system.entity.Role;
import com.yunshu.zhixue.modules.system.entity.RolePermission;
import com.yunshu.zhixue.modules.system.mapper.AdminUserMapper;
import com.yunshu.zhixue.modules.system.mapper.PermissionMapper;
import com.yunshu.zhixue.modules.system.mapper.RoleMapper;
import com.yunshu.zhixue.modules.system.mapper.RolePermissionMapper;
import com.yunshu.zhixue.security.LoginUser;
import com.yunshu.zhixue.security.SecurityUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 角色权限管理业务（A-L01 ~ A-L05），仅超级管理员可访问。
 */
@Service
public class RoleAdminService {

    private final RoleMapper roleMapper;
    private final PermissionMapper permissionMapper;
    private final RolePermissionMapper rolePermissionMapper;
    private final AdminUserMapper adminUserMapper;
    private final OperationLogService operationLogService;

    public RoleAdminService(RoleMapper roleMapper,
                            PermissionMapper permissionMapper,
                            RolePermissionMapper rolePermissionMapper,
                            AdminUserMapper adminUserMapper,
                            OperationLogService operationLogService) {
        this.roleMapper = roleMapper;
        this.permissionMapper = permissionMapper;
        this.rolePermissionMapper = rolePermissionMapper;
        this.adminUserMapper = adminUserMapper;
        this.operationLogService = operationLogService;
    }

    /** A-L01 角色卡片列表 */
    public List<RoleListItem> listRoles() {
        assertSuperAdmin();
        List<Role> roles = roleMapper.selectList(new LambdaQueryWrapper<Role>().orderByAsc(Role::getId));

        // 一次性统计各角色下的用户数，避免循环单条查询
        Map<Long, Long> userCountByRole = new HashMap<>();
        for (AdminUser user : adminUserMapper.selectList(new LambdaQueryWrapper<AdminUser>()
                .select(AdminUser::getRoleId))) {
            if (user.getRoleId() != null) {
                userCountByRole.merge(user.getRoleId(), 1L, Long::sum);
            }
        }

        List<RoleListItem> result = new ArrayList<>();
        for (Role role : roles) {
            boolean superAdmin = SecurityConstants.ROLE_SUPER_ADMIN.equals(role.getCode());
            List<String> permissions;
            if (superAdmin) {
                permissions = permissionMapper.selectAllLeafCodes().stream().sorted().toList();
            } else {
                permissions = permissionMapper.selectLeafCodesByRoleId(role.getId()).stream().sorted().toList();
            }
            result.add(new RoleListItem(role.getId(), role.getName(), role.getCode(), role.getDescription(),
                    userCountByRole.getOrDefault(role.getId(), 0L), superAdmin, permissions));
        }
        return result;
    }

    /** A-L02 新增角色 */
    @Transactional(rollbackFor = Exception.class)
    public void createRole(CreateRoleRequest request, String ip) {
        assertSuperAdmin();
        String name = request.getName().trim();
        String code = request.getCode().trim();
        if (roleMapper.countByCodeIncludingDeleted(code) > 0) {
            throw new BizException(ErrorCode.NAME_DUPLICATED, "角色编码已存在");
        }
        String description = request.getDescription() == null ? null : request.getDescription().trim();
        if (description != null && description.isEmpty()) {
            description = null;
        }
        Role role = new Role();
        role.setName(name);
        role.setCode(code);
        role.setDescription(description);
        roleMapper.insert(role);
        recordLog("新增", "角色", name, ip);
    }

    /** A-L03 删除角色 */
    @Transactional(rollbackFor = Exception.class)
    public void deleteRole(Long id, String ip) {
        assertSuperAdmin();
        Role role = roleMapper.selectById(id);
        if (role == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "角色不存在");
        }
        if (SecurityConstants.ROLE_SUPER_ADMIN.equals(role.getCode())) {
            throw new BizException(ErrorCode.BUILTIN_ACCOUNT_PROTECTED, "超级管理员角色不可删除");
        }
        long userCount = adminUserMapper.selectCount(new LambdaQueryWrapper<AdminUser>()
                .eq(AdminUser::getRoleId, id));
        if (userCount > 0) {
            throw new BizException(ErrorCode.ROLE_IN_USE);
        }
        roleMapper.deleteById(id);
        recordLog("删除", "角色", role.getName(), ip);
    }

    /** A-L04 权限树（roleId 缺省时全部未勾选） */
    public List<PermissionTreeGroup> permissionTree(Long roleId) {
        assertSuperAdmin();
        Set<Long> checkedLeafIds = new LinkedHashSet<>();
        if (roleId != null) {
            Role role = roleMapper.selectById(roleId);
            if (role == null) {
                throw new BizException(ErrorCode.NOT_FOUND, "角色不存在");
            }
            for (Permission permission : permissionMapper.selectLeafPermissionsByRoleId(roleId)) {
                checkedLeafIds.add(permission.getId());
            }
        }

        List<Permission> groups = permissionMapper.selectList(new LambdaQueryWrapper<Permission>()
                .eq(Permission::getType, 1)
                .orderByAsc(Permission::getSortOrder)
                .orderByAsc(Permission::getId));
        List<Permission> leaves = permissionMapper.selectList(new LambdaQueryWrapper<Permission>()
                .eq(Permission::getType, 2)
                .orderByAsc(Permission::getSortOrder)
                .orderByAsc(Permission::getId));

        Map<Long, List<PermissionTreeItem>> leavesByGroup = new HashMap<>();
        for (Permission leaf : leaves) {
            if (leaf.getParentId() == null) {
                continue;
            }
            leavesByGroup.computeIfAbsent(leaf.getParentId(), key -> new ArrayList<>())
                    .add(new PermissionTreeItem(leaf.getId(), leaf.getName(), leaf.getCode(),
                            checkedLeafIds.contains(leaf.getId())));
        }

        List<PermissionTreeGroup> result = new ArrayList<>();
        for (Permission group : groups) {
            result.add(new PermissionTreeGroup(group.getId(), group.getName(), group.getCode(),
                    leavesByGroup.getOrDefault(group.getId(), List.of())));
        }
        return result;
    }

    /** A-L05 保存角色权限：全量覆盖 role_permission（含自动补齐/移除组节点） */
    @Transactional(rollbackFor = Exception.class)
    public void savePermissions(Long id, SaveRolePermissionsRequest request, String ip) {
        assertSuperAdmin();
        Role role = roleMapper.selectById(id);
        if (role == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "角色不存在");
        }
        if (SecurityConstants.ROLE_SUPER_ADMIN.equals(role.getCode())) {
            throw new BizException(ErrorCode.BUILTIN_ACCOUNT_PROTECTED, "超级管理员角色权限不可编辑");
        }

        List<Long> requestedIds = request.getPermissionIds() == null ? List.of() : request.getPermissionIds();
        Set<Long> leafIds = new LinkedHashSet<>();
        for (Long permissionId : requestedIds) {
            if (permissionId == null || permissionId <= 0) {
                throw new BizException(ErrorCode.PERMISSION_SAVE_FAILED, "权限保存失败");
            }
            leafIds.add(permissionId);
        }

        List<Permission> allPermissions = permissionMapper.selectList(new LambdaQueryWrapper<>());
        Map<Long, Permission> permissionById = new HashMap<>();
        for (Permission permission : allPermissions) {
            permissionById.put(permission.getId(), permission);
        }

        Set<Long> finalIds = new LinkedHashSet<>();
        for (Long leafId : leafIds) {
            Permission leaf = permissionById.get(leafId);
            if (leaf == null || leaf.getType() == null || leaf.getType() != 2) {
                throw new BizException(ErrorCode.PERMISSION_SAVE_FAILED, "权限保存失败");
            }
            finalIds.add(leafId);
            if (leaf.getParentId() != null && permissionById.containsKey(leaf.getParentId())) {
                // 组内至少一个叶子被授权时自动补齐组节点
                finalIds.add(leaf.getParentId());
            }
        }

        try {
            rolePermissionMapper.delete(new LambdaQueryWrapper<RolePermission>()
                    .eq(RolePermission::getRoleId, id));
            LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
            for (Long permissionId : finalIds) {
                RolePermission relation = new RolePermission();
                relation.setRoleId(id);
                relation.setPermissionId(permissionId);
                relation.setCreatedAt(now);
                rolePermissionMapper.insert(relation);
            }
        } catch (Exception ex) {
            throw new BizException(ErrorCode.PERMISSION_SAVE_FAILED, "权限保存失败");
        }

        recordLog("修改", "角色", role.getName() + "（权限）", ip);
    }

    private void assertSuperAdmin() {
        LoginUser loginUser = SecurityUtils.getCurrentUser();
        if (!SecurityConstants.ROLE_SUPER_ADMIN.equals(loginUser.roleCode())) {
            throw new BizException(ErrorCode.FORBIDDEN, "仅超级管理员可访问");
        }
    }

    private void recordLog(String action, String targetType, String targetName, String ip) {
        LoginUser currentUser = SecurityUtils.getCurrentUser();
        operationLogService.record(currentUser.userId(), currentUser.account(), action,
                targetType, targetName, ip);
    }
}
