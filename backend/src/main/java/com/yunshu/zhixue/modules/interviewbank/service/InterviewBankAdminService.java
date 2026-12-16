package com.yunshu.zhixue.modules.interviewbank.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.yunshu.zhixue.common.enums.InterviewQuestionSource;
import com.yunshu.zhixue.common.enums.InterviewQuestionStatus;
import com.yunshu.zhixue.common.exception.BizException;
import com.yunshu.zhixue.common.exception.ErrorCode;
import com.yunshu.zhixue.common.response.PageResult;
import com.yunshu.zhixue.modules.interviewbank.dto.InterviewQuestionDetailResponse;
import com.yunshu.zhixue.modules.interviewbank.dto.InterviewQuestionListItem;
import com.yunshu.zhixue.modules.interviewbank.dto.SaveInterviewQuestionRequest;
import com.yunshu.zhixue.modules.interviewbank.entity.InterviewQuestion;
import com.yunshu.zhixue.modules.interviewbank.mapper.InterviewQuestionMapper;
import com.yunshu.zhixue.modules.subject.entity.Subject;
import com.yunshu.zhixue.modules.subject.mapper.SubjectMapper;
import com.yunshu.zhixue.modules.system.service.OperationLogService;
import com.yunshu.zhixue.security.LoginUser;
import com.yunshu.zhixue.security.SecurityUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 面试题库管理业务（A-I01 ~ A-I05）：列表、详情、手工录入、编辑、删除。
 */
@Service
public class InterviewBankAdminService {

    private static final int MAX_CONTENT_LENGTH = 2000;
    private static final int MAX_REFERENCE_ANSWER_LENGTH = 10000;
    private static final int MAX_TOPIC_LENGTH = 50;
    private static final int MAX_TAGS_LENGTH = 255;
    private static final int DEFAULT_DIFFICULTY = 2;

    private static final Pattern TAG_SPLITTER = Pattern.compile("[,，、;；]");

    private final InterviewQuestionMapper interviewQuestionMapper;
    private final SubjectMapper subjectMapper;
    private final OperationLogService operationLogService;

    public InterviewBankAdminService(InterviewQuestionMapper interviewQuestionMapper,
                                     SubjectMapper subjectMapper,
                                     OperationLogService operationLogService) {
        this.interviewQuestionMapper = interviewQuestionMapper;
        this.subjectMapper = subjectMapper;
        this.operationLogService = operationLogService;
    }

    /** A-I01 面试题列表（分页 + 关键词/学科/主题模糊/难度/只看未分类筛选） */
    public PageResult<InterviewQuestionListItem> list(String keyword, Long subjectId, String topic,
                                                      Integer difficulty, Boolean unclassified,
                                                      int page, int pageSize) {
        if (page < 1 || pageSize < 1 || pageSize > 100) {
            throw new BizException(ErrorCode.PARAM_INVALID, "分页参数不合法");
        }
        if (subjectId != null && subjectId <= 0) {
            throw new BizException(ErrorCode.PARAM_INVALID, "学科筛选参数不合法");
        }
        if (difficulty != null && (difficulty < 1 || difficulty > 3)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "难度筛选参数不合法");
        }
        String trimmedKeyword = keyword == null ? "" : keyword.trim();
        String trimmedTopic = topic == null ? "" : topic.trim();
        boolean onlyUnclassified = Boolean.TRUE.equals(unclassified);
        if (onlyUnclassified && !trimmedTopic.isEmpty()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "主题筛选与只看未分类不能同时使用");
        }

        LambdaQueryWrapper<InterviewQuestion> wrapper = new LambdaQueryWrapper<>();
        if (!trimmedKeyword.isEmpty()) {
            wrapper.like(InterviewQuestion::getContent, trimmedKeyword);
        }
        if (subjectId != null) {
            wrapper.eq(InterviewQuestion::getSubjectId, subjectId);
        }
        if (!trimmedTopic.isEmpty()) {
            wrapper.like(InterviewQuestion::getTopic, trimmedTopic);
        }
        if (onlyUnclassified) {
            wrapper.and(inner -> inner.isNull(InterviewQuestion::getTopic)
                    .or().eq(InterviewQuestion::getTopic, ""));
        }
        if (difficulty != null) {
            wrapper.eq(InterviewQuestion::getDifficulty, difficulty);
        }
        wrapper.orderByDesc(InterviewQuestion::getCreatedAt).orderByDesc(InterviewQuestion::getId);

        Page<InterviewQuestion> pageResult = interviewQuestionMapper.selectPage(
                new Page<>(page, pageSize), wrapper);
        List<InterviewQuestion> records = pageResult.getRecords();

        List<InterviewQuestionListItem> items = new ArrayList<>(records.size());
        if (records.isEmpty()) {
            return PageResult.of(items, pageResult.getTotal(), page, pageSize);
        }
        Set<Long> subjectIds = new LinkedHashSet<>();
        for (InterviewQuestion question : records) {
            if (question.getSubjectId() != null) {
                subjectIds.add(question.getSubjectId());
            }
        }
        java.util.Map<Long, String> subjectNameMap = new java.util.HashMap<>();
        if (!subjectIds.isEmpty()) {
            for (Subject subject : subjectMapper.selectBatchIds(subjectIds)) {
                subjectNameMap.put(subject.getId(), subject.getName());
            }
        }
        for (InterviewQuestion question : records) {
            items.add(new InterviewQuestionListItem(
                    question.getId(),
                    question.getSubjectId(),
                    subjectNameMap.get(question.getSubjectId()),
                    question.getContent(),
                    question.getTopic(),
                    question.getDifficulty(),
                    question.getTags(),
                    question.getSourceType(),
                    question.getSourceDocName(),
                    question.getSourceSeq(),
                    question.getStatus(),
                    question.getCreatedAt()
            ));
        }
        return PageResult.of(items, pageResult.getTotal(), page, pageSize);
    }

    /** A-I02 面试题详情 */
    public InterviewQuestionDetailResponse detail(Long id) {
        InterviewQuestion question = requireQuestion(id);
        Subject subject = question.getSubjectId() == null
                ? null
                : subjectMapper.selectById(question.getSubjectId());
        return new InterviewQuestionDetailResponse(
                question.getId(),
                question.getSubjectId(),
                subject == null ? null : subject.getName(),
                question.getContent(),
                question.getReferenceAnswer(),
                question.getTopic(),
                question.getDifficulty(),
                question.getTags(),
                question.getSourceType(),
                question.getSourceDocName(),
                question.getSourceSeq(),
                question.getStatus(),
                question.getCreatedAt(),
                question.getUpdatedAt()
        );
    }

    /** A-I03 手工录入题目（来源=手工录入，状态=已上架） */
    @Transactional(rollbackFor = Exception.class)
    public void create(SaveInterviewQuestionRequest request, String ip) {
        NormalizedQuestion normalized = validateAndNormalize(request);
        InterviewQuestion question = new InterviewQuestion();
        question.setSubjectId(normalized.subjectId);
        question.setContent(normalized.content);
        question.setReferenceAnswer(normalized.referenceAnswer);
        question.setTopic(normalized.topic);
        question.setDifficulty(normalized.difficulty);
        question.setTags(normalized.tags);
        question.setSourceType(InterviewQuestionSource.MANUAL.getCode());
        question.setSourceDocName(null);
        question.setSourceSeq(null);
        question.setStatus(InterviewQuestionStatus.ONLINE.getCode());
        interviewQuestionMapper.insert(question);
        recordLog("新增", "面试题", normalized.content, ip);
    }

    /** A-I04 编辑题目（全字段覆盖；来源三字段与状态不因编辑而变） */
    @Transactional(rollbackFor = Exception.class)
    public void update(Long id, SaveInterviewQuestionRequest request, String ip) {
        requireQuestion(id);
        NormalizedQuestion normalized = validateAndNormalize(request);
        InterviewQuestion update = new InterviewQuestion();
        update.setId(id);
        update.setSubjectId(normalized.subjectId);
        update.setContent(normalized.content);
        update.setReferenceAnswer(normalized.referenceAnswer);
        update.setTopic(normalized.topic);
        update.setDifficulty(normalized.difficulty);
        update.setTags(normalized.tags);
        interviewQuestionMapper.updateInterviewQuestionFields(update);
        recordLog("修改", "面试题", normalized.content, ip);
    }

    /** A-I05 删除题目（逻辑删除） */
    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id, String ip) {
        InterviewQuestion existing = requireQuestion(id);
        interviewQuestionMapper.deleteById(id);
        recordLog("删除", "面试题", existing.getContent(), ip);
    }

    // ============================
    // 校验与归一化辅助
    // ============================

    private InterviewQuestion requireQuestion(Long id) {
        InterviewQuestion question = id == null ? null : interviewQuestionMapper.selectById(id);
        if (question == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "面试题不存在或已删除");
        }
        return question;
    }

    private NormalizedQuestion validateAndNormalize(SaveInterviewQuestionRequest request) {
        if (request.getSubjectId() == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "请选择所属学科");
        }
        Subject subject = subjectMapper.selectById(request.getSubjectId());
        if (subject == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "所属学科不存在或已删除");
        }
        String content = request.getContent() == null ? "" : request.getContent().trim();
        if (content.isEmpty()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "题干不能为空");
        }
        if (content.length() > MAX_CONTENT_LENGTH) {
            throw new BizException(ErrorCode.PARAM_INVALID, "题干不能超过2000个字符");
        }
        String referenceAnswer = request.getReferenceAnswer() == null
                ? null : request.getReferenceAnswer().trim();
        if (referenceAnswer != null && referenceAnswer.isEmpty()) {
            referenceAnswer = null;
        }
        if (referenceAnswer != null && referenceAnswer.length() > MAX_REFERENCE_ANSWER_LENGTH) {
            throw new BizException(ErrorCode.PARAM_INVALID, "参考答案不能超过10000个字符");
        }
        String topic = request.getTopic() == null ? null : request.getTopic().trim();
        if (topic != null && topic.isEmpty()) {
            topic = null;
        }
        if (topic != null && topic.length() > MAX_TOPIC_LENGTH) {
            throw new BizException(ErrorCode.PARAM_INVALID, "主题不能超过50个字符");
        }
        Integer difficulty = request.getDifficulty() == null
                ? DEFAULT_DIFFICULTY : request.getDifficulty();
        if (difficulty < 1 || difficulty > 3) {
            throw new BizException(ErrorCode.PARAM_INVALID, "难度取值不合法");
        }
        List<String> tagErrors = new ArrayList<>();
        String tags = normalizeTags(request.getTags(), "标签", tagErrors);
        if (!tagErrors.isEmpty()) {
            throw new BizException(ErrorCode.PARAM_INVALID, tagErrors.get(0));
        }
        NormalizedQuestion normalized = new NormalizedQuestion();
        normalized.subjectId = subject.getId();
        normalized.content = content;
        normalized.referenceAnswer = referenceAnswer;
        normalized.topic = topic;
        normalized.difficulty = difficulty;
        normalized.tags = tags;
        return normalized;
    }

    /**
     * 标签归一化：按中英文逗号/顿号/分号拆分、去首尾空格、去重，以半角逗号拼接。
     */
    static String normalizeTags(String raw, String fieldName, List<String> errors) {
        if (raw == null || raw.trim().isEmpty()) {
            return null;
        }
        Set<String> tags = new LinkedHashSet<>();
        for (String part : TAG_SPLITTER.split(raw)) {
            String trimmed = part.trim();
            if (!trimmed.isEmpty()) {
                tags.add(trimmed);
            }
        }
        if (tags.isEmpty()) {
            return null;
        }
        String joined = String.join(",", tags);
        if (joined.length() > MAX_TAGS_LENGTH) {
            errors.add(fieldName + "不能超过255个字符");
            return null;
        }
        return joined;
    }

    private void recordLog(String action, String targetType, String targetName, String ip) {
        LoginUser currentUser = SecurityUtils.getCurrentUser();
        operationLogService.record(currentUser.userId(), currentUser.account(), action,
                targetType, targetName, ip);
    }

    private static class NormalizedQuestion {
        Long subjectId;
        String content;
        String referenceAnswer;
        String topic;
        Integer difficulty;
        String tags;
    }
}
