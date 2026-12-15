package com.yunshu.zhixue.modules.system.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 保存系统基本信息请求（A-T02）。
 */
public class UpdateSystemSettingRequest {

    @NotBlank(message = "平台名称不能为空")
    @Size(max = 50, message = "平台名称不能超过50个字符")
    private String siteName;

    @Size(max = 1000, message = "平台描述不能超过1000个字符")
    private String siteDescription;

    @Size(max = 500, message = "Logo 地址不能超过500个字符")
    private String logoUrl;

    @Size(max = 500, message = "默认头像地址不能超过500个字符")
    private String defaultAvatar;

    public String getSiteName() {
        return siteName;
    }

    public void setSiteName(String siteName) {
        this.siteName = siteName;
    }

    public String getSiteDescription() {
        return siteDescription;
    }

    public void setSiteDescription(String siteDescription) {
        this.siteDescription = siteDescription;
    }

    public String getLogoUrl() {
        return logoUrl;
    }

    public void setLogoUrl(String logoUrl) {
        this.logoUrl = logoUrl;
    }

    public String getDefaultAvatar() {
        return defaultAvatar;
    }

    public void setDefaultAvatar(String defaultAvatar) {
        this.defaultAvatar = defaultAvatar;
    }
}
