package com.yunshu.zhixue.modules.portal.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.yunshu.zhixue.common.constant.SecurityConstants;
import com.yunshu.zhixue.common.exception.BizException;
import com.yunshu.zhixue.common.exception.ErrorCode;
import com.yunshu.zhixue.config.JwtProperties;
import com.yunshu.zhixue.modules.portal.dto.PortalDtos;
import com.yunshu.zhixue.modules.portal.entity.PortalStudent;
import com.yunshu.zhixue.modules.portal.mapper.PortalStudentMapper;
import com.yunshu.zhixue.security.JwtTokenService;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/**
 * 学员端认证业务（P-A01 ~ P-A08）。
 */
@Service
public class PortalAuthService {

    private static final Logger log = LoggerFactory.getLogger(PortalAuthService.class);
    private static final Pattern MOBILE_PATTERN = Pattern.compile("^1[3-9]\\d{9}$");
    private static final Pattern EMAIL_PATTERN = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");
    private static final String SMS_CODE_PREFIX = "sms:code:";
    private static final String SMS_FAIL_PREFIX = "sms:fail:";
    private static final String SMS_COOLDOWN_PREFIX = "sms:cd:";
    private static final String SMS_DAILY_PREFIX = "sms:daily:";
    private static final String RESET_TOKEN_PREFIX = "portal:reset:";
    private static final String LOGIN_FAIL_PREFIX = "login:fail:portal:";
    private static final String REFRESH_TOKEN_PREFIX = "auth:refresh:portal:";
    private static final Duration CODE_TTL = Duration.ofMinutes(5);
    private static final Duration RESET_TTL = Duration.ofMinutes(10);
    private static final Duration LOCK_DURATION = Duration.ofMinutes(5);
    private static final int DAILY_SMS_LIMIT = 10;
    private static final int LOCK_THRESHOLD = 5;

    private final PortalStudentMapper studentMapper;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenService jwtTokenService;
    private final JwtProperties jwtProperties;
    private final StringRedisTemplate redis;
    private final Environment environment;

    public PortalAuthService(PortalStudentMapper studentMapper,
                             PasswordEncoder passwordEncoder,
                             JwtTokenService jwtTokenService,
                             JwtProperties jwtProperties,
                             StringRedisTemplate redis,
                             Environment environment) {
        this.studentMapper = studentMapper;
        this.passwordEncoder = passwordEncoder;
        this.jwtTokenService = jwtTokenService;
        this.jwtProperties = jwtProperties;
        this.redis = redis;
        this.environment = environment;
    }

    /** P-A01 发送短信验证码（开发态回显 devCode） */
    public PortalDtos.SmsCodeResponse sendSmsCode(PortalDtos.SmsCodeRequest request) {
        String mobile = requireMobile(request.mobile());
        String type = request.type() == null ? "" : request.type().trim();
        if (!List.of("register", "login", "reset").contains(type)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "验证码类型不合法");
        }
        if ("register".equals(type) && findActiveByMobile(mobile) != null) {
            throw new BizException(ErrorCode.CONTACT_OCCUPIED, "该手机号已注册，请直接登录");
        }
        if ("reset".equals(type) && findActiveByMobile(mobile) == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "该手机号尚未注册");
        }
        Boolean cooled = redis.opsForValue().setIfAbsent(SMS_COOLDOWN_PREFIX + type + ":" + mobile,
                "1", Duration.ofSeconds(60));
        if (!Boolean.TRUE.equals(cooled)) {
            throw new BizException(ErrorCode.RATE_LIMITED, "操作过于频繁，请稍后再试");
        }
        String day = LocalDateTime.now(ZoneOffset.UTC).format(DateTimeFormatter.BASIC_ISO_DATE);
        String dailyKey = SMS_DAILY_PREFIX + type + ":" + mobile + ":" + day;
        Long dailyCount = redis.opsForValue().increment(dailyKey);
        if (dailyCount != null && dailyCount == 1) {
            redis.expire(dailyKey, Duration.ofDays(1));
        }
        if (dailyCount != null && dailyCount > DAILY_SMS_LIMIT) {
            throw new BizException(ErrorCode.CAPTCHA_DAILY_LIMIT, "验证码每日发送达上限");
        }
        String code = String.valueOf(100000 + (int) (Math.random() * 900000));
        redis.opsForValue().set(SMS_CODE_PREFIX + type + ":" + mobile, code, CODE_TTL);
        redis.delete(SMS_FAIL_PREFIX + type + ":" + mobile);
        log.info("学员端验证码 type={} mobile={} code={}", type, mobile, code);
        String devCode = environment.acceptsProfiles(Profiles.of("dev")) ? code : null;
        return new PortalDtos.SmsCodeResponse((int) CODE_TTL.toSeconds(), devCode);
    }

    /** P-A02 注册 */
    public PortalDtos.TokenPair register(PortalDtos.RegisterRequest request) {
        String mobile = requireMobile(request.mobile());
        if (findActiveByMobile(mobile) != null) {
            throw new BizException(ErrorCode.CONTACT_OCCUPIED, "该手机号已注册");
        }
        verifySmsCode("register", mobile, request.code());
        validatePassword(request.password());
        PortalStudent student = new PortalStudent();
        student.setMobile(mobile);
        student.setPasswordHash(passwordEncoder.encode(request.password()));
        student.setNickname("用户" + mobile.substring(mobile.length() - 4));
        student.setGender(0);
        student.setGuideFinished(0);
        student.setStatus(1);
        student.setLastLoginAt(LocalDateTime.now(ZoneOffset.UTC));
        studentMapper.insert(student);
        return issueTokens(student);
    }

    /** P-A03 密码登录（手机号或邮箱） */
    public PortalDtos.TokenPair loginByPassword(PortalDtos.PasswordLoginRequest request) {
        String account = request.account() == null ? "" : request.account().trim();
        if (account.isEmpty()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "请输入手机号或邮箱");
        }
        String failKey = LOGIN_FAIL_PREFIX + account;
        if (Boolean.TRUE.equals(redis.hasKey(failKey))
                && Long.parseLong(String.valueOf(redis.opsForValue().get(failKey))) >= LOCK_THRESHOLD) {
            throw new BizException(ErrorCode.ACCOUNT_LOCKED, "账号因连续错误被临时锁定");
        }
        PortalStudent student = findActiveByAccount(account);
        boolean matched = student != null && student.getPasswordHash() != null
                && passwordEncoder.matches(request.password() == null ? "" : request.password(),
                student.getPasswordHash());
        if (!matched) {
            Long count = redis.opsForValue().increment(failKey);
            redis.expire(failKey, LOCK_DURATION);
            if (count != null && count >= LOCK_THRESHOLD) {
                throw new BizException(ErrorCode.ACCOUNT_LOCKED, "账号因连续错误被临时锁定");
            }
            throw new BizException(ErrorCode.CREDENTIALS_INVALID, "账号或密码错误");
        }
        ensureEnabled(student);
        redis.delete(failKey);
        touchLogin(student);
        return issueTokens(student);
    }

    /** P-A04 验证码登录 */
    public PortalDtos.TokenPair loginBySms(PortalDtos.SmsLoginRequest request) {
        String mobile = requireMobile(request.mobile());
        verifySmsCode("login", mobile, request.code());
        PortalStudent student = findActiveByMobile(mobile);
        if (student == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "该手机号尚未注册，请先注册");
        }
        ensureEnabled(student);
        touchLogin(student);
        return issueTokens(student);
    }

    /** P-A05 找回密码·校验验证码 */
    public PortalDtos.ResetVerifyResponse verifyResetCode(PortalDtos.ResetVerifyRequest request) {
        String mobile = requireMobile(request.mobile());
        verifySmsCode("reset", mobile, request.code());
        if (findActiveByMobile(mobile) == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "该手机号尚未注册");
        }
        String token = UUID.randomUUID().toString().replace("-", "");
        redis.opsForValue().set(RESET_TOKEN_PREFIX + token, mobile, RESET_TTL);
        return new PortalDtos.ResetVerifyResponse(token);
    }

    /** P-A06 找回密码·重置 */
    public void resetPassword(PortalDtos.ResetRequest request) {
        String token = request.resetToken() == null ? "" : request.resetToken().trim();
        String mobile = token.isEmpty() ? null : redis.opsForValue().get(RESET_TOKEN_PREFIX + token);
        if (mobile == null) {
            throw new BizException(ErrorCode.CONFLICT, "重置凭证已失效，请重新验证");
        }
        validatePassword(request.newPassword());
        PortalStudent student = findActiveByMobile(mobile);
        if (student == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "该手机号尚未注册");
        }
        PortalStudent update = new PortalStudent();
        update.setId(student.getId());
        update.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        studentMapper.updateById(update);
        redis.delete(RESET_TOKEN_PREFIX + token);
    }

    /** P-A07 刷新令牌 */
    public PortalDtos.TokenPair refresh(String refreshToken) {
        if (refreshToken == null || refreshToken.isBlank()) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        Claims claims;
        try {
            claims = jwtTokenService.parseRefreshToken(refreshToken, SecurityConstants.AUD_PORTAL);
        } catch (JwtException | IllegalArgumentException ex) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        String jti = claims.getId();
        String subject = claims.getSubject();
        String stored = jti == null ? null : redis.opsForValue().get(REFRESH_TOKEN_PREFIX + jti);
        if (jti == null || stored == null || !stored.equals(subject)) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        redis.delete(REFRESH_TOKEN_PREFIX + jti);
        Long studentId;
        try {
            studentId = Long.valueOf(subject);
        } catch (NumberFormatException ex) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        PortalStudent student = studentMapper.selectById(studentId);
        if (student == null || student.getStatus() == null || student.getStatus() != 1) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        return issueTokens(student);
    }

    /** P-A08 登出（幂等） */
    public void logout(String authorizationHeader, String refreshToken) {
        if (authorizationHeader != null && authorizationHeader.startsWith(SecurityConstants.TOKEN_PREFIX)) {
            try {
                Claims claims = jwtTokenService.parseAccessToken(
                        authorizationHeader.substring(SecurityConstants.TOKEN_PREFIX.length()),
                        SecurityConstants.AUD_PORTAL);
                blacklist(claims);
            } catch (JwtException | IllegalArgumentException ignored) {
                // 幂等
            }
        }
        if (refreshToken != null && !refreshToken.isBlank()) {
            try {
                Claims claims = jwtTokenService.parseRefreshToken(refreshToken, SecurityConstants.AUD_PORTAL);
                if (claims.getId() != null) {
                    redis.delete(REFRESH_TOKEN_PREFIX + claims.getId());
                }
            } catch (JwtException | IllegalArgumentException ignored) {
                // 幂等
            }
        }
    }

    // ============================
    // 辅助
    // ============================
    private PortalDtos.TokenPair issueTokens(PortalStudent student) {
        String account = student.getMobile();
        String access = jwtTokenService.createAccessToken(SecurityConstants.AUD_PORTAL, student.getId(), account);
        String refresh = jwtTokenService.createRefreshToken(SecurityConstants.AUD_PORTAL, student.getId(), account);
        try {
            Claims claims = jwtTokenService.parseRefreshToken(refresh, SecurityConstants.AUD_PORTAL);
            redis.opsForValue().set(REFRESH_TOKEN_PREFIX + claims.getId(),
                    String.valueOf(student.getId()), jwtProperties.getRefreshTokenTtl());
        } catch (Exception ignored) {
            // 理论上不会失败
        }
        return new PortalDtos.TokenPair(access, refresh);
    }

    private void blacklist(Claims claims) {
        if (claims.getId() == null || claims.getExpiration() == null) {
            return;
        }
        long ttlMillis = claims.getExpiration().getTime() - new Date().getTime();
        if (ttlMillis > 0) {
            redis.opsForValue().set(SecurityConstants.TOKEN_BLACKLIST_PREFIX + claims.getId(), "1",
                    ttlMillis, TimeUnit.MILLISECONDS);
        }
    }

    private void touchLogin(PortalStudent student) {
        PortalStudent update = new PortalStudent();
        update.setId(student.getId());
        update.setLastLoginAt(LocalDateTime.now(ZoneOffset.UTC));
        studentMapper.updateById(update);
    }

    private void ensureEnabled(PortalStudent student) {
        if (student.getStatus() == null || student.getStatus() != 1) {
            throw new BizException(ErrorCode.ACCOUNT_DISABLED, "账号已禁用");
        }
    }

    private PortalStudent findActiveByMobile(String mobile) {
        return studentMapper.selectOne(new LambdaQueryWrapper<PortalStudent>()
                .eq(PortalStudent::getMobile, mobile).last("LIMIT 1"));
    }

    private PortalStudent findActiveByAccount(String account) {
        if (MOBILE_PATTERN.matcher(account).matches()) {
            return findActiveByMobile(account);
        }
        if (EMAIL_PATTERN.matcher(account).matches()) {
            List<PortalStudent> list = studentMapper.selectList(new LambdaQueryWrapper<PortalStudent>()
                    .eq(PortalStudent::getEmail, account).last("LIMIT 2"));
            if (list.size() > 1) {
                throw new BizException(ErrorCode.CREDENTIALS_INVALID, "账号或密码错误");
            }
            return list.isEmpty() ? null : list.get(0);
        }
        return null;
    }

    private void verifySmsCode(String type, String mobile, String code) {
        String codeKey = SMS_CODE_PREFIX + type + ":" + mobile;
        String stored = redis.opsForValue().get(codeKey);
        if (stored == null) {
            throw new BizException(ErrorCode.CAPTCHA_INVALID, "验证码错误或已失效");
        }
        String input = code == null ? "" : code.trim();
        if (!stored.equals(input)) {
            String failKey = SMS_FAIL_PREFIX + type + ":" + mobile;
            Long fails = redis.opsForValue().increment(failKey);
            redis.expire(failKey, CODE_TTL);
            if (fails != null && fails >= 5) {
                redis.delete(codeKey);
                redis.delete(failKey);
                throw new BizException(ErrorCode.CAPTCHA_INVALID, "验证码错误次数过多，请重新获取");
            }
            throw new BizException(ErrorCode.CAPTCHA_INVALID, "验证码错误或已失效");
        }
        redis.delete(codeKey);
        redis.delete(SMS_FAIL_PREFIX + type + ":" + mobile);
    }

    private String requireMobile(String mobile) {
        String trimmed = mobile == null ? "" : mobile.trim();
        if (!MOBILE_PATTERN.matcher(trimmed).matches()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "请输入正确的手机号");
        }
        return trimmed;
    }

    private void validatePassword(String password) {
        if (password == null || password.length() < 6 || password.length() > 20) {
            throw new BizException(ErrorCode.PARAM_INVALID, "密码长度为6-20位");
        }
    }
}
