package com.yunshu.zhixue.modules.system.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.yunshu.zhixue.modules.system.dto.SystemSettingResponse;
import com.yunshu.zhixue.modules.system.dto.UpdateSystemSettingRequest;
import com.yunshu.zhixue.modules.system.entity.SystemSetting;
import com.yunshu.zhixue.modules.system.mapper.SystemSettingMapper;
import com.yunshu.zhixue.security.LoginUser;
import com.yunshu.zhixue.security.SecurityUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 系统基本信息设置（A-T01 ~ A-T03）。
 */
@Service
public class SystemSettingService {

    public static final String DEFAULT_SITE_NAME = "云枢智学";
    private static final String KEY_SITE_NAME = "site_name";
    private static final String KEY_SITE_DESCRIPTION = "site_description";
    private static final String KEY_LOGO_URL = "logo_url";
    private static final String KEY_DEFAULT_AVATAR = "default_avatar";

    private final SystemSettingMapper systemSettingMapper;
    private final OperationLogService operationLogService;

    public SystemSettingService(SystemSettingMapper systemSettingMapper,
                                OperationLogService operationLogService) {
        this.systemSettingMapper = systemSettingMapper;
        this.operationLogService = operationLogService;
    }

    /**
     * A-T01 获取系统基本信息：siteName 为空兜底「云枢智学」，其余可为 null。
     */
    public SystemSettingResponse getSettings() {
        Map<String, String> values = loadRawValues();
        String siteName = values.get(KEY_SITE_NAME);
        return new SystemSettingResponse(
                siteName == null || siteName.isBlank() ? DEFAULT_SITE_NAME : siteName,
                normalizeNullable(values.get(KEY_SITE_DESCRIPTION)),
                normalizeNullable(values.get(KEY_LOGO_URL)),
                normalizeNullable(values.get(KEY_DEFAULT_AVATAR))
        );
    }

    /**
     * A-T02 保存系统基本信息：空白字符串统一存 NULL（清空该项语义）。
     */
    @Transactional(rollbackFor = Exception.class)
    public SystemSettingResponse updateSettings(UpdateSystemSettingRequest request, String ip) {
        String siteName = request.getSiteName() == null ? null : request.getSiteName().trim();
        upsert(KEY_SITE_NAME, siteName);
        upsert(KEY_SITE_DESCRIPTION, normalizeNullable(request.getSiteDescription()));
        upsert(KEY_LOGO_URL, normalizeNullable(request.getLogoUrl()));
        upsert(KEY_DEFAULT_AVATAR, normalizeNullable(request.getDefaultAvatar()));

        LoginUser currentUser = SecurityUtils.getCurrentUser();
        operationLogService.record(currentUser.userId(), currentUser.account(), "修改",
                "系统设置", "基本信息设置", ip);
        return getSettings();
    }

    /**
     * A-T03 恢复默认设置：site_name = 云枢智学，其余三项置 NULL。
     */
    @Transactional(rollbackFor = Exception.class)
    public SystemSettingResponse resetSettings(String ip) {
        upsert(KEY_SITE_NAME, DEFAULT_SITE_NAME);
        upsert(KEY_SITE_DESCRIPTION, null);
        upsert(KEY_LOGO_URL, null);
        upsert(KEY_DEFAULT_AVATAR, null);

        LoginUser currentUser = SecurityUtils.getCurrentUser();
        operationLogService.record(currentUser.userId(), currentUser.account(), "修改",
                "系统设置", "恢复默认设置", ip);
        return getSettings();
    }

    private Map<String, String> loadRawValues() {
        List<SystemSetting> rows = systemSettingMapper.selectList(new LambdaQueryWrapper<>());
        Map<String, String> values = new HashMap<>();
        for (SystemSetting row : rows) {
            values.put(row.getConfigKey(), row.getConfigValue());
        }
        return values;
    }

    private void upsert(String key, String value) {
        SystemSetting existing = systemSettingMapper.selectOne(new LambdaQueryWrapper<SystemSetting>()
                .eq(SystemSetting::getConfigKey, key)
                .last("LIMIT 1"));
        if (existing == null) {
            SystemSetting setting = new SystemSetting();
            setting.setConfigKey(key);
            setting.setConfigValue(value);
            setting.setCreatedAt(LocalDateTime.now(ZoneOffset.UTC));
            setting.setUpdatedAt(LocalDateTime.now(ZoneOffset.UTC));
            systemSettingMapper.insert(setting);
        } else {
            systemSettingMapper.update(null, new LambdaUpdateWrapper<SystemSetting>()
                    .eq(SystemSetting::getId, existing.getId())
                    .set(SystemSetting::getConfigValue, value));
        }
    }

    private String normalizeNullable(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
