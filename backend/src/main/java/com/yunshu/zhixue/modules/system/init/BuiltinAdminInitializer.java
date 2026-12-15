package com.yunshu.zhixue.modules.system.init;

import com.yunshu.zhixue.modules.system.entity.AdminUser;
import com.yunshu.zhixue.modules.system.service.AdminAccountQueryService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.util.regex.Pattern;

/**
 * 内置超级管理员初始化（03 文档 § 内置管理员、04 文档 Q9）：
 * 启动时取 app.default-password（环境变量 APP_DEFAULT_PASSWORD）编码为 BCrypt 写入内置管理员 admin；
 * 种子哈希非法 BCrypt 时视为未初始化，已初始化（合法 BCrypt）后不再改写。
 */
@Component
public class BuiltinAdminInitializer implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(BuiltinAdminInitializer.class);
    /** 合法 BCrypt 哈希格式：$2a$ / $2b$ / $2y$ + cost(2位) + 53 位 Base64 字符 */
    private static final Pattern BCRYPT_PATTERN = Pattern.compile("^\\$2[aby]\\$\\d{2}\\$[./A-Za-z0-9]{53}$");

    private final AdminAccountQueryService adminAccountQueryService;
    private final PasswordEncoder passwordEncoder;
    private final String defaultPassword;

    public BuiltinAdminInitializer(AdminAccountQueryService adminAccountQueryService,
                                   PasswordEncoder passwordEncoder,
                                   @Value("${app.default-password:}") String defaultPassword) {
        this.adminAccountQueryService = adminAccountQueryService;
        this.passwordEncoder = passwordEncoder;
        this.defaultPassword = defaultPassword;
    }

    @Override
    public void run(ApplicationArguments args) {
        AdminUser builtinAdmin = adminAccountQueryService.findBuiltinAdmin();
        if (builtinAdmin == null) {
            log.warn("未找到内置超级管理员账号，跳过默认密码初始化");
            return;
        }
        if (isValidBcryptHash(builtinAdmin.getPasswordHash())) {
            return;
        }
        if (defaultPassword == null || defaultPassword.isBlank()) {
            log.warn("配置项 app.default-password（环境变量 APP_DEFAULT_PASSWORD）未填写，跳过内置管理员默认密码初始化");
            return;
        }
        adminAccountQueryService.updatePasswordHash(builtinAdmin.getId(), passwordEncoder.encode(defaultPassword));
        log.info("已为内置超级管理员 {} 初始化默认密码（BCrypt）", builtinAdmin.getUsername());
    }

    private boolean isValidBcryptHash(String hash) {
        return hash != null && BCRYPT_PATTERN.matcher(hash).matches();
    }
}
