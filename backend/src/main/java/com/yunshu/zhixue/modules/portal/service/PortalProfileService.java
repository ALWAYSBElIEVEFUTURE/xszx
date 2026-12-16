package com.yunshu.zhixue.modules.portal.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.yunshu.zhixue.common.exception.BizException;
import com.yunshu.zhixue.common.exception.ErrorCode;
import com.yunshu.zhixue.modules.portal.dto.PortalDtos;
import com.yunshu.zhixue.modules.portal.entity.InterviewRecord;
import com.yunshu.zhixue.modules.portal.entity.PortalStudent;
import com.yunshu.zhixue.modules.portal.entity.PracticeRecord;
import com.yunshu.zhixue.modules.portal.entity.WrongQuestion;
import com.yunshu.zhixue.modules.portal.mapper.InterviewRecordMapper;
import com.yunshu.zhixue.modules.portal.mapper.PortalStudentMapper;
import com.yunshu.zhixue.modules.portal.mapper.PracticeRecordMapper;
import com.yunshu.zhixue.modules.portal.mapper.WrongQuestionMapper;
import com.yunshu.zhixue.modules.subject.mapper.SubjectMapper;
import com.yunshu.zhixue.modules.system.service.AdminFileService;
import com.yunshu.zhixue.security.SecurityUtils;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 学员端个人中心（P-M01 ~ P-M05）。
 */
@Service
public class PortalProfileService {

    private static final Pattern EMAIL_PATTERN = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");
    private static final long MAX_AVATAR_SIZE = 5L * 1024 * 1024;

    private final PortalStudentMapper studentMapper;
    private final PracticeRecordMapper practiceRecordMapper;
    private final InterviewRecordMapper interviewRecordMapper;
    private final WrongQuestionMapper wrongQuestionMapper;
    private final SubjectMapper subjectMapper;
    private final PasswordEncoder passwordEncoder;
    private final AdminFileService adminFileService;

    public PortalProfileService(PortalStudentMapper studentMapper,
                                PracticeRecordMapper practiceRecordMapper,
                                InterviewRecordMapper interviewRecordMapper,
                                WrongQuestionMapper wrongQuestionMapper,
                                SubjectMapper subjectMapper,
                                PasswordEncoder passwordEncoder,
                                AdminFileService adminFileService) {
        this.studentMapper = studentMapper;
        this.practiceRecordMapper = practiceRecordMapper;
        this.interviewRecordMapper = interviewRecordMapper;
        this.wrongQuestionMapper = wrongQuestionMapper;
        this.subjectMapper = subjectMapper;
        this.passwordEncoder = passwordEncoder;
        this.adminFileService = adminFileService;
    }

    public PortalStudent currentStudent() {
        Long userId = SecurityUtils.getCurrentUserId();
        PortalStudent student = studentMapper.selectById(userId);
        if (student == null) {
            throw new BizException(ErrorCode.UNAUTHORIZED, "学员账号不存在");
        }
        return student;
    }

    /** P-M01 个人信息 */
    public Map<String, Object> getProfile() {
        PortalStudent student = currentStudent();
        long practiceCount = practiceRecordMapper.selectCount(new LambdaQueryWrapper<PracticeRecord>()
                .eq(PracticeRecord::getStudentId, student.getId()));
        long interviewCount = interviewRecordMapper.selectCount(new LambdaQueryWrapper<InterviewRecord>()
                .eq(InterviewRecord::getStudentId, student.getId()));
        long wrongCount = wrongQuestionMapper.selectCount(new LambdaQueryWrapper<WrongQuestion>()
                .eq(WrongQuestion::getStudentId, student.getId()));
        long totalDays = practiceRecordMapper.countStudyDays(student.getId());
        int accuracyRate = practiceRecordMapper.selectAccuracyRate(student.getId());

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", student.getId());
        result.put("nickname", student.getNickname());
        result.put("mobile", maskMobile(student.getMobile()));
        result.put("email", student.getEmail());
        result.put("gender", student.getGender());
        result.put("preferredSubjectId", student.getPreferredSubjectId());
        result.put("avatar", student.getAvatar());
        result.put("guideFinished", student.getGuideFinished() != null && student.getGuideFinished() == 1);
        Map<String, Object> stats = new LinkedHashMap<>();
        stats.put("practiceCount", practiceCount);
        stats.put("interviewCount", interviewCount);
        stats.put("wrongQuestionCount", wrongCount);
        result.put("stats", stats);
        Map<String, Object> study = new LinkedHashMap<>();
        study.put("totalDays", totalDays);
        study.put("accuracyRate", accuracyRate);
        result.put("study", study);
        return result;
    }

    /** P-M02 修改资料 */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> updateProfile(PortalDtos.ProfileUpdateRequest request) {
        PortalStudent student = currentStudent();
        String nickname = request.nickname() == null ? student.getNickname()
                : request.nickname().trim();
        if (nickname == null || nickname.isEmpty() || nickname.length() > 20) {
            throw new BizException(ErrorCode.PARAM_INVALID, "用户名不能为空且不超过20个字符");
        }
        String email = request.email() == null ? null : request.email().trim();
        if (email != null && email.isEmpty()) {
            email = null;
        }
        if (email != null) {
            if (!EMAIL_PATTERN.matcher(email).matches()) {
                throw new BizException(ErrorCode.PARAM_INVALID, "请输入正确的邮箱格式");
            }
            Long exists = studentMapper.selectCount(new LambdaQueryWrapper<PortalStudent>()
                    .eq(PortalStudent::getEmail, email)
                    .ne(PortalStudent::getId, student.getId()));
            if (exists != null && exists > 0) {
                throw new BizException(ErrorCode.CONTACT_OCCUPIED, "该邮箱已被使用");
            }
        }
        Integer gender = request.gender() == null ? student.getGender() : request.gender();
        if (gender == null || gender < 0 || gender > 2) {
            throw new BizException(ErrorCode.PARAM_INVALID, "性别取值不合法");
        }
        Long preferredSubjectId = request.preferredSubjectId() != null
                ? request.preferredSubjectId() : student.getPreferredSubjectId();
        if (preferredSubjectId != null && subjectMapper.selectById(preferredSubjectId) == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "所选学科不存在");
        }
        String avatar = request.avatar();
        if (avatar != null && !avatar.isBlank() && !avatar.startsWith("/files/")) {
            throw new BizException(ErrorCode.PARAM_INVALID, "头像地址不合法");
        }
        LambdaUpdateWrapper<PortalStudent> wrapper = new LambdaUpdateWrapper<PortalStudent>()
                .eq(PortalStudent::getId, student.getId())
                .set(PortalStudent::getNickname, nickname)
                .set(PortalStudent::getEmail, email)
                .set(PortalStudent::getGender, gender)
                .set(PortalStudent::getPreferredSubjectId, preferredSubjectId)
                .set(PortalStudent::getUpdatedAt, LocalDateTime.now(ZoneOffset.UTC));
        if (request.avatar() != null) {
            wrapper.set(PortalStudent::getAvatar, avatar == null || avatar.isBlank() ? null : avatar.trim());
        }
        studentMapper.update(null, wrapper);
        return getProfile();
    }

    /** P-M03 修改密码 */
    @Transactional(rollbackFor = Exception.class)
    public void updatePassword(PortalDtos.PasswordUpdateRequest request) {
        PortalStudent student = currentStudent();
        if (student.getPasswordHash() == null
                || !passwordEncoder.matches(request.oldPassword() == null ? "" : request.oldPassword(),
                student.getPasswordHash())) {
            throw new BizException(ErrorCode.CREDENTIALS_INVALID, "原密码错误");
        }
        String newPassword = request.newPassword();
        if (newPassword == null || newPassword.length() < 6 || newPassword.length() > 20) {
            throw new BizException(ErrorCode.PARAM_INVALID, "新密码长度为6-20位");
        }
        PortalStudent update = new PortalStudent();
        update.setId(student.getId());
        update.setPasswordHash(passwordEncoder.encode(newPassword));
        studentMapper.updateById(update);
    }

    /** P-M04 完成新手引导（幂等） */
    @Transactional(rollbackFor = Exception.class)
    public void finishGuide() {
        PortalStudent student = currentStudent();
        LambdaUpdateWrapper<PortalStudent> wrapper = new LambdaUpdateWrapper<PortalStudent>()
                .eq(PortalStudent::getId, student.getId())
                .set(PortalStudent::getGuideFinished, 1)
                .set(PortalStudent::getUpdatedAt, LocalDateTime.now(ZoneOffset.UTC));
        studentMapper.update(null, wrapper);
    }

    /** P-M05 上传头像 */
    public Map<String, Object> uploadAvatar(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BizException(ErrorCode.FILE_INVALID, "请选择要上传的头像");
        }
        if (file.getSize() > MAX_AVATAR_SIZE) {
            throw new BizException(ErrorCode.FILE_INVALID, "图片大小不能超过 5MB");
        }
        String url = adminFileService.uploadImage(file);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("url", url);
        return result;
    }

    private String maskMobile(String mobile) {
        if (mobile == null || mobile.length() < 7) {
            return mobile;
        }
        return mobile.substring(0, 3) + "****" + mobile.substring(mobile.length() - 4);
    }
}
