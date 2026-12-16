package com.yunshu.zhixue.modules.portal.dto;

import java.util.List;

/**
 * 学员端接口请求 / 响应 DTO 集合。
 */
public final class PortalDtos {

    private PortalDtos() {
    }

    public record SmsCodeRequest(String mobile, String type) {
    }

    public record SmsCodeResponse(int expireSeconds, String devCode) {
    }

    public record RegisterRequest(String mobile, String code, String password) {
    }

    public record PasswordLoginRequest(String account, String password) {
    }

    public record SmsLoginRequest(String mobile, String code) {
    }

    public record ResetVerifyRequest(String mobile, String code) {
    }

    public record ResetRequest(String resetToken, String newPassword) {
    }

    public record TokenPair(String accessToken, String refreshToken) {
    }

    public record ResetVerifyResponse(String resetToken) {
    }

    public record ProfileUpdateRequest(String nickname, String email, Integer gender,
                                       Long preferredSubjectId, String avatar) {
    }

    public record PasswordUpdateRequest(String oldPassword, String newPassword) {
    }

    public record PracticeStartRequest(String source, Long questionId, Long subjectId, Long stageId,
                                       Integer type, Integer difficulty, Integer count, Integer mode,
                                       String practiceId, List<Long> ids) {
    }

    public record PracticeAnswerItem(Long questionId, Object answer, Integer durationSeconds) {
    }

    public record PracticeSubmitRequest(List<PracticeAnswerItem> answers, Integer mode) {
    }

    public record RouteCompleteRequest(Long courseId) {
    }

    public record InterviewStartRequest(Long subjectId, Integer difficulty, Integer count) {
    }

    public record InterviewAnswerItem(Integer order, String studentAnswer, Integer durationSeconds) {
    }

    public record InterviewGradeRequest(Integer order, String studentAnswer, Integer durationSeconds) {
    }

    public record InterviewFinishRequest(List<InterviewAnswerItem> answers) {
    }
}
