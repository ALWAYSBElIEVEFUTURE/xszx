package com.yunshu.zhixue.modules.system.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.yunshu.zhixue.common.constant.SecurityConstants;
import com.yunshu.zhixue.common.exception.BizException;
import com.yunshu.zhixue.common.exception.ErrorCode;
import com.yunshu.zhixue.common.response.PageResult;
import com.yunshu.zhixue.modules.system.dto.BatchIdsRequest;
import com.yunshu.zhixue.modules.system.dto.BatchStatusRequest;
import com.yunshu.zhixue.modules.system.dto.CreateUserRequest;
import com.yunshu.zhixue.modules.system.dto.ResetPasswordResponse;
import com.yunshu.zhixue.modules.system.dto.RoleOptionItem;
import com.yunshu.zhixue.modules.system.dto.UpdateUserRequest;
import com.yunshu.zhixue.modules.system.dto.UserDetailResponse;
import com.yunshu.zhixue.modules.system.dto.UserListItem;
import com.yunshu.zhixue.modules.system.dto.UserRecentOperation;
import com.yunshu.zhixue.modules.system.entity.AdminUser;
import com.yunshu.zhixue.modules.system.entity.OperationLog;
import com.yunshu.zhixue.modules.system.entity.Role;
import com.yunshu.zhixue.modules.system.mapper.AdminUserMapper;
import com.yunshu.zhixue.modules.system.mapper.OperationLogMapper;
import com.yunshu.zhixue.modules.system.mapper.RoleMapper;
import com.yunshu.zhixue.security.LoginUser;
import com.yunshu.zhixue.security.SecurityUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 管理端用户管理业务（A-M01 ~ A-M09）。
 */
@Service
public class AdminUserAdminService {

    private final AdminUserMapper adminUserMapper;
    private final RoleMapper roleMapper;
    private final OperationLogMapper operationLogMapper;
    private final PasswordEncoder passwordEncoder;
    private final SystemSettingService systemSettingService;
    private final OperationLogService operationLogService;
    private final String defaultPassword;

    public AdminUserAdminService(AdminUserMapper adminUserMapper,
                                 RoleMapper roleMapper,
                                 OperationLogMapper operationLogMapper,
                                 PasswordEncoder passwordEncoder,
                                 SystemSettingService systemSettingService,
                                 OperationLogService operationLogService,
                                 @Value("${app.default-password:}") String defaultPassword) {
        this.adminUserMapper = adminUserMapper;
        this.roleMapper = roleMapper;
        this.operationLogMapper = operationLogMapper;
        this.passwordEncoder = passwordEncoder;
        this.systemSettingService = systemSettingService;
        this.operationLogService = operationLogService;
        this.defaultPassword = defaultPassword;
    }

    /** A-M01 用户列表 */
    public PageResult<UserListItem> list(String keyword, Long roleId, Integer status, int page, int pageSize) {
        if (page < 1 || pageSize < 1 || pageSize > 100) {
            throw new BizException(ErrorCode.PARAM_INVALID, "分页参数不合法");
        }
        LambdaQueryWrapper<AdminUser> wrapper = new LambdaQueryWrapper<>();
        if (keyword != null && !keyword.isBlank()) {
            String kw = keyword.trim();
            wrapper.and(w -> w.like(AdminUser::getUsername, kw).or().like(AdminUser::getMobile, kw));
        }
        if (roleId != null) {
            wrapper.eq(AdminUser::getRoleId, roleId);
        }
        if (status != null) {
            wrapper.eq(AdminUser::getStatus, status);
        }
        wrapper.orderByDesc(AdminUser::getCreatedAt).orderByDesc(AdminUser::getId);

        Page<AdminUser> pageResult = adminUserMapper.selectPage(new Page<>(page, pageSize), wrapper);
        Map<Long, Role> roleMap = loadRoleMap();
        String defaultAvatar = systemSettingService.getSettings().defaultAvatar();
        List<UserListItem> list = pageResult.getRecords().stream().map(user -> {
            Role role = roleMap.get(user.getRoleId());
            String avatarUrl = user.getAvatar();
            if (avatarUrl == null || avatarUrl.isBlank()) {
                avatarUrl = defaultAvatar;
            }
            return new UserListItem(user.getId(), user.getUsername(), user.getMobile(), user.getEmail(),
                    avatarUrl, user.getRoleId(), role == null ? null : role.getName(),
                    role == null ? null : role.getCode(), user.getStatus(), user.getIsBuiltin(),
                    user.getLastLoginAt(), user.getCreatedAt());
        }).toList();
        return PageResult.of(list, pageResult.getTotal(), page, pageSize);
    }

    /** A-M09 角色下拉选项（排除超级管理员角色） */
    public List<RoleOptionItem> roleOptions() {
        return roleMapper.selectList(new LambdaQueryWrapper<Role>()
                        .ne(Role::getCode, SecurityConstants.ROLE_SUPER_ADMIN)
                        .orderByAsc(Role::getId))
                .stream()
                .map(role -> new RoleOptionItem(role.getId(), role.getName(), role.getCode()))
                .toList();
    }

    /** A-M02 新增后台用户 */
    @Transactional(rollbackFor = Exception.class)
    public void create(CreateUserRequest request, String ip) {
        String username = request.getUsername().trim();
        String mobile = request.getMobile().trim();
        if (adminUserMapper.countByUsernameIncludingDeleted(username) > 0) {
            throw new BizException(ErrorCode.NAME_DUPLICATED, "用户名已存在");
        }
        if (adminUserMapper.countByMobileIncludingDeleted(mobile) > 0) {
            throw new BizException(ErrorCode.MOBILE_DUPLICATED, "手机号已存在");
        }
        Role role = roleMapper.selectById(request.getRoleId());
        if (role == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "所选角色不存在");
        }
        if (SecurityConstants.ROLE_SUPER_ADMIN.equals(role.getCode())) {
            throw new BizException(ErrorCode.BUILTIN_ACCOUNT_PROTECTED, "不可分配超级管理员角色");
        }

        AdminUser user = new AdminUser();
        user.setUsername(username);
        user.setPasswordHash(passwordEncoder.encode(request.getPassword()));
        user.setMobile(mobile);
        user.setEmail(normalizeNullable(request.getEmail()));
        user.setRoleId(request.getRoleId());
        user.setStatus(request.getStatus());
        user.setIsBuiltin(0);
        adminUserMapper.insert(user);

        recordLog("新增", "后台用户", username, ip);
    }

    /** A-M03 编辑用户 */
    @Transactional(rollbackFor = Exception.class)
    public void update(Long id, UpdateUserRequest request, String ip) {
        AdminUser existing = adminUserMapper.selectById(id);
        if (existing == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "用户不存在");
        }
        LoginUser currentUser = SecurityUtils.getCurrentUser();
        String username = request.getUsername().trim();
        String mobile = request.getMobile().trim();

        if (!username.equals(existing.getUsername())
                && adminUserMapper.countByUsernameIncludingDeleted(username) > 0) {
            throw new BizException(ErrorCode.NAME_DUPLICATED, "用户名已存在");
        }
        if (!mobile.equals(existing.getMobile())
                && adminUserMapper.countByMobileIncludingDeleted(mobile) > 0) {
            throw new BizException(ErrorCode.MOBILE_DUPLICATED, "手机号已存在");
        }

        Role role = roleMapper.selectById(request.getRoleId());
        if (role == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "所选角色不存在");
        }
        boolean builtin = existing.getIsBuiltin() != null && existing.getIsBuiltin() == 1;
        if (builtin) {
            if (!request.getRoleId().equals(existing.getRoleId())) {
                throw new BizException(ErrorCode.BUILTIN_ACCOUNT_PROTECTED, "内置账号不可修改角色");
            }
            if (request.getStatus() != null && request.getStatus() == 0) {
                throw new BizException(ErrorCode.BUILTIN_ACCOUNT_PROTECTED, "内置账号不可禁用");
            }
        } else if (SecurityConstants.ROLE_SUPER_ADMIN.equals(role.getCode())) {
            throw new BizException(ErrorCode.BUILTIN_ACCOUNT_PROTECTED, "不可分配超级管理员角色");
        }
        if (id.equals(currentUser.userId()) && request.getStatus() != null && request.getStatus() == 0) {
            throw new BizException(ErrorCode.BUILTIN_ACCOUNT_PROTECTED, "不能禁用当前登录账号");
        }

        LambdaUpdateWrapper<AdminUser> update = new LambdaUpdateWrapper<AdminUser>()
                .eq(AdminUser::getId, id)
                .set(AdminUser::getUsername, username)
                .set(AdminUser::getMobile, mobile)
                .set(AdminUser::getEmail, normalizeNullable(request.getEmail()))
                .set(AdminUser::getRoleId, request.getRoleId())
                .set(AdminUser::getStatus, request.getStatus());
        String newPassword = request.getNewPassword();
        if (newPassword != null && !newPassword.isBlank()) {
            if (newPassword.length() < 6 || newPassword.length() > 20) {
                throw new BizException(ErrorCode.PARAM_INVALID, "新密码长度为6-20位");
            }
            update.set(AdminUser::getPasswordHash, passwordEncoder.encode(newPassword));
        }
        adminUserMapper.update(null, update);

        recordLog("修改", "后台用户", username, ip);
    }

    /** A-M04 批量启用/禁用 */
    @Transactional(rollbackFor = Exception.class)
    public void batchStatus(BatchStatusRequest request, String ip) {
        List<Long> ids = normalizeIds(request.getIds());
        LoginUser currentUser = SecurityUtils.getCurrentUser();
        if (request.getStatus() == 0 && ids.contains(currentUser.userId())) {
            throw new BizException(ErrorCode.BUILTIN_ACCOUNT_PROTECTED, "不能禁用当前登录账号");
        }
        List<AdminUser> users = adminUserMapper.selectBatchIds(ids);
        if (users.size() != ids.size()) {
            throw new BizException(ErrorCode.NOT_FOUND, "部分用户不存在或已被删除");
        }
        if (request.getStatus() == 0) {
            for (AdminUser user : users) {
                if (user.getIsBuiltin() != null && user.getIsBuiltin() == 1) {
                    throw new BizException(ErrorCode.BUILTIN_ACCOUNT_PROTECTED, "内置账号不可禁用");
                }
            }
        }
        adminUserMapper.update(null, new LambdaUpdateWrapper<AdminUser>()
                .in(AdminUser::getId, ids)
                .set(AdminUser::getStatus, request.getStatus()));
        recordLog("禁用启用", "后台用户", ids.size() + " 个用户", ip);
    }

    /** A-M05 删除用户（逻辑删除） */
    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id, String ip) {
        LoginUser currentUser = SecurityUtils.getCurrentUser();
        if (id.equals(currentUser.userId())) {
            throw new BizException(ErrorCode.BUILTIN_ACCOUNT_PROTECTED, "不能删除当前登录账号");
        }
        AdminUser existing = adminUserMapper.selectById(id);
        if (existing == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "用户不存在");
        }
        if (existing.getIsBuiltin() != null && existing.getIsBuiltin() == 1) {
            throw new BizException(ErrorCode.BUILTIN_ACCOUNT_PROTECTED, "内置账号不可删除");
        }
        adminUserMapper.deleteById(id);
        recordLog("删除", "后台用户", existing.getUsername(), ip);
    }

    /** A-M06 批量删除用户（逻辑删除） */
    @Transactional(rollbackFor = Exception.class)
    public void batchDelete(BatchIdsRequest request, String ip) {
        List<Long> ids = normalizeIds(request.getIds());
        LoginUser currentUser = SecurityUtils.getCurrentUser();
        if (ids.contains(currentUser.userId())) {
            throw new BizException(ErrorCode.BUILTIN_ACCOUNT_PROTECTED, "不能删除当前登录账号");
        }
        List<AdminUser> users = adminUserMapper.selectBatchIds(ids);
        if (users.size() != ids.size()) {
            throw new BizException(ErrorCode.NOT_FOUND, "部分用户不存在或已被删除");
        }
        for (AdminUser user : users) {
            if (user.getIsBuiltin() != null && user.getIsBuiltin() == 1) {
                throw new BizException(ErrorCode.BUILTIN_ACCOUNT_PROTECTED, "内置账号不可删除");
            }
        }
        adminUserMapper.deleteBatchIds(ids);
        recordLog("删除", "后台用户", ids.size() + " 个后台用户", ip);
    }

    /** A-M07 重置为默认密码并返回明文一次 */
    @Transactional(rollbackFor = Exception.class)
    public ResetPasswordResponse resetPassword(Long id, String ip) {
        AdminUser existing = adminUserMapper.selectById(id);
        if (existing == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "用户不存在");
        }
        if (defaultPassword == null || defaultPassword.isBlank()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "未配置默认密码");
        }
        adminUserMapper.update(null, new LambdaUpdateWrapper<AdminUser>()
                .eq(AdminUser::getId, id)
                .set(AdminUser::getPasswordHash, passwordEncoder.encode(defaultPassword)));
        recordLog("修改", "后台用户", "重置密码：" + existing.getUsername(), ip);
        return new ResetPasswordResponse(defaultPassword);
    }

    /** A-M08 用户详情 + 最近 10 条操作 */
    public UserDetailResponse detail(Long id) {
        AdminUser user = adminUserMapper.selectById(id);
        if (user == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "用户不存在");
        }
        Role role = roleMapper.selectById(user.getRoleId());
        String avatarUrl = user.getAvatar();
        if (avatarUrl == null || avatarUrl.isBlank()) {
            avatarUrl = systemSettingService.getSettings().defaultAvatar();
        }
        List<OperationLog> logs = operationLogMapper.selectList(new LambdaQueryWrapper<OperationLog>()
                .eq(OperationLog::getUserId, id)
                .orderByDesc(OperationLog::getCreatedAt)
                .orderByDesc(OperationLog::getId)
                .last("LIMIT 10"));
        List<UserRecentOperation> recentOperations = logs.stream()
                .map(log -> new UserRecentOperation(log.getId(), log.getAction(), log.getTargetType(),
                        log.getTargetName(), log.getCreatedAt()))
                .toList();
        return new UserDetailResponse(user.getId(), user.getUsername(), user.getMobile(), user.getEmail(),
                avatarUrl, user.getRoleId(), role == null ? null : role.getName(),
                role == null ? null : role.getCode(), user.getStatus(), user.getIsBuiltin(),
                user.getLastLoginAt(), user.getCreatedAt(), recentOperations);
    }

    private List<Long> normalizeIds(List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "请选择要操作的用户");
        }
        Set<Long> unique = new LinkedHashSet<>();
        for (Long id : ids) {
            if (id == null || id <= 0) {
                throw new BizException(ErrorCode.PARAM_INVALID, "用户ID不合法");
            }
            unique.add(id);
        }
        if (unique.size() > 100) {
            throw new BizException(ErrorCode.PARAM_INVALID, "单次最多操作100个用户");
        }
        return new ArrayList<>(unique);
    }

    private Map<Long, Role> loadRoleMap() {
        Map<Long, Role> map = new HashMap<>();
        for (Role role : roleMapper.selectList(new LambdaQueryWrapper<>())) {
            map.put(role.getId(), role);
        }
        return map;
    }

    private String normalizeNullable(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private void recordLog(String action, String targetType, String targetName, String ip) {
        LoginUser currentUser = SecurityUtils.getCurrentUser();
        operationLogService.record(currentUser.userId(), currentUser.account(), action,
                targetType, targetName, ip);
    }
}
