package com.yunshu.zhixue.modules.question.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.yunshu.zhixue.common.exception.BizException;
import com.yunshu.zhixue.common.exception.ErrorCode;
import com.yunshu.zhixue.common.response.PageResult;
import com.yunshu.zhixue.modules.question.dto.QuestionAnswerStatsRow;
import com.yunshu.zhixue.modules.question.dto.QuestionAuditRequest;
import com.yunshu.zhixue.modules.question.dto.QuestionBatchIdsRequest;
import com.yunshu.zhixue.modules.question.dto.QuestionBatchStatusRequest;
import com.yunshu.zhixue.modules.question.dto.QuestionDetailResponse;
import com.yunshu.zhixue.modules.question.dto.QuestionListItem;
import com.yunshu.zhixue.modules.question.dto.QuestionOptionInput;
import com.yunshu.zhixue.modules.question.dto.QuestionOptionItem;
import com.yunshu.zhixue.modules.question.dto.QuestionStageGroup;
import com.yunshu.zhixue.modules.question.dto.QuestionStageOption;
import com.yunshu.zhixue.modules.question.dto.QuestionStatsResponse;
import com.yunshu.zhixue.modules.question.dto.QuestionStatsRow;
import com.yunshu.zhixue.modules.question.dto.QuestionStatusRequest;
import com.yunshu.zhixue.modules.question.dto.SaveQuestionRequest;
import com.yunshu.zhixue.modules.question.entity.Question;
import com.yunshu.zhixue.modules.question.entity.QuestionOption;
import com.yunshu.zhixue.modules.question.mapper.QuestionMapper;
import com.yunshu.zhixue.modules.question.mapper.QuestionOptionMapper;
import com.yunshu.zhixue.modules.subject.entity.Stage;
import com.yunshu.zhixue.modules.subject.entity.Subject;
import com.yunshu.zhixue.modules.subject.mapper.StageMapper;
import com.yunshu.zhixue.modules.subject.mapper.SubjectMapper;
import com.yunshu.zhixue.modules.system.service.OperationLogService;
import com.yunshu.zhixue.security.LoginUser;
import com.yunshu.zhixue.security.SecurityUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 题库管理业务（A-Q01 ~ A-Q11）：统计、列表、详情、增删改、审核与状态流转。
 */
@Service
public class QuestionAdminService {

    private static final int TYPE_SINGLE = 1;
    private static final int TYPE_MULTIPLE = 2;
    private static final int TYPE_JUDGE = 3;
    private static final int TYPE_SHORT = 4;

    private static final int STATUS_ONLINE = 1;
    private static final int STATUS_OFFLINE = 2;
    private static final int STATUS_PENDING = 3;
    private static final int STATUS_REJECTED = 5;

    private static final int MAX_CONTENT_LENGTH = 2000;
    private static final int MAX_OPTION_LENGTH = 500;
    private static final int MAX_TAGS_LENGTH = 255;
    private static final int MAX_REJECT_REASON_LENGTH = 255;

    private final QuestionMapper questionMapper;
    private final QuestionOptionMapper questionOptionMapper;
    private final StageMapper stageMapper;
    private final SubjectMapper subjectMapper;
    private final OperationLogService operationLogService;

    public QuestionAdminService(QuestionMapper questionMapper,
                                QuestionOptionMapper questionOptionMapper,
                                StageMapper stageMapper,
                                SubjectMapper subjectMapper,
                                OperationLogService operationLogService) {
        this.questionMapper = questionMapper;
        this.questionOptionMapper = questionOptionMapper;
        this.stageMapper = stageMapper;
        this.subjectMapper = subjectMapper;
        this.operationLogService = operationLogService;
    }

    /** A-Q01 统计卡 7 项 + 按学科分组的阶段字典 */
    public QuestionStatsResponse stats() {
        QuestionStatsRow row = questionMapper.selectQuestionStats();
        List<QuestionStageGroup> stages = buildStageGroups();
        return new QuestionStatsResponse(
                row == null ? 0 : safe(row.getTotalCount()),
                row == null ? 0 : safe(row.getPublishedCount()),
                row == null ? 0 : safe(row.getPendingCount()),
                row == null ? 0 : safe(row.getSingleCount()),
                row == null ? 0 : safe(row.getMultipleCount()),
                row == null ? 0 : safe(row.getJudgeCount()),
                row == null ? 0 : safe(row.getShortCount()),
                stages
        );
    }

    /** A-Q02 题目列表（分页 + 关键词/学科/阶段/题型/难度/状态筛选） */
    public PageResult<QuestionListItem> list(String keyword, Long subjectId, Long stageId,
                                             Integer type, Integer difficulty, Integer status,
                                             int page, int pageSize) {
        if (page < 1 || pageSize < 1 || pageSize > 100) {
            throw new BizException(ErrorCode.PARAM_INVALID, "分页参数不合法");
        }
        LambdaQueryWrapper<Question> wrapper = buildFilterWrapper(keyword, subjectId, stageId,
                type, difficulty, status);
        if (wrapper == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "筛选参数不合法");
        }
        wrapper.orderByDesc(Question::getCreatedAt).orderByDesc(Question::getId);
        Page<Question> pageResult = questionMapper.selectPage(new Page<>(page, pageSize), wrapper);
        List<Question> records = pageResult.getRecords();

        Map<Long, Stage> stageMap = new HashMap<>();
        Map<Long, Subject> subjectMap = new HashMap<>();
        if (!records.isEmpty()) {
            Set<Long> stageIds = new LinkedHashSet<>();
            for (Question question : records) {
                if (question.getStageId() != null) {
                    stageIds.add(question.getStageId());
                }
            }
            if (!stageIds.isEmpty()) {
                Set<Long> subjectIds = new LinkedHashSet<>();
                for (Stage stage : stageMapper.selectBatchIds(stageIds)) {
                    stageMap.put(stage.getId(), stage);
                    if (stage.getSubjectId() != null) {
                        subjectIds.add(stage.getSubjectId());
                    }
                }
                if (!subjectIds.isEmpty()) {
                    for (Subject subject : subjectMapper.selectBatchIds(subjectIds)) {
                        subjectMap.put(subject.getId(), subject);
                    }
                }
            }
        }

        List<QuestionListItem> items = new ArrayList<>(records.size());
        for (Question question : records) {
            Stage stage = stageMap.get(question.getStageId());
            Subject subject = stage == null ? null : subjectMap.get(stage.getSubjectId());
            items.add(new QuestionListItem(
                    question.getId(),
                    question.getContent(),
                    question.getStageId(),
                    stage == null ? null : stage.getName(),
                    stage == null ? null : stage.getSubjectId(),
                    subject == null ? null : subject.getName(),
                    question.getType(),
                    question.getDifficulty(),
                    question.getStatus(),
                    question.getRejectReason(),
                    question.getTags(),
                    question.getCreatedAt()
            ));
        }
        return PageResult.of(items, pageResult.getTotal(), page, pageSize);
    }

    /** A-Q03 题目详情 + 选项 + 答题统计 */
    public QuestionDetailResponse detail(Long id) {
        Question question = requireQuestion(id);
        Stage stage = stageMapper.selectById(question.getStageId());
        Subject subject = stage == null ? null : subjectMapper.selectById(stage.getSubjectId());
        List<QuestionOption> optionRows = questionOptionMapper.selectList(
                new LambdaQueryWrapper<QuestionOption>()
                        .eq(QuestionOption::getQuestionId, id)
                        .orderByAsc(QuestionOption::getSortOrder)
                        .orderByAsc(QuestionOption::getOptionKey));
        List<QuestionOptionItem> options = new ArrayList<>(optionRows.size());
        for (QuestionOption option : optionRows) {
            options.add(new QuestionOptionItem(option.getOptionKey(), option.getOptionText(),
                    Integer.valueOf(1).equals(option.getIsCorrect()), option.getSortOrder()));
        }
        QuestionAnswerStatsRow stats = questionMapper.selectAnswerStats(id);
        long doneCount = stats == null ? 0 : safe(stats.getDoneCount());
        long correctCount = stats == null ? 0 : safe(stats.getCorrectCount());
        long accuracyRate = doneCount <= 0 ? 0 : Math.round(correctCount * 100.0 / doneCount);
        return new QuestionDetailResponse(
                question.getId(),
                question.getContent(),
                question.getStageId(),
                stage == null ? null : stage.getName(),
                stage == null ? null : stage.getSubjectId(),
                subject == null ? null : subject.getName(),
                question.getType(),
                question.getDifficulty(),
                question.getStatus(),
                question.getRejectReason(),
                question.getAnswer(),
                question.getAnalysis(),
                question.getTags(),
                options,
                doneCount,
                correctCount,
                accuracyRate,
                question.getCreatedAt()
        );
    }

    /** A-Q04 新增题目（初始待审核） */
    @Transactional(rollbackFor = Exception.class)
    public void create(SaveQuestionRequest request, String ip) {
        NormalizedQuestion normalized = validateAndNormalize(request);
        Question question = new Question();
        question.setStageId(normalized.stageId);
        question.setType(normalized.type);
        question.setDifficulty(normalized.difficulty);
        question.setContent(normalized.content);
        question.setAnswer(normalized.answer);
        question.setAnalysis(normalized.analysis);
        question.setTags(normalized.tags);
        question.setStatus(STATUS_PENDING);
        question.setRejectReason(null);
        questionMapper.insert(question);
        insertOptions(question.getId(), normalized.options);
        recordLog("新增", "题目", question.getContent(), ip);
    }

    /** A-Q05 编辑题目（全量覆盖；状态保持，已驳回编辑后回到待审核并清空驳回原因） */
    @Transactional(rollbackFor = Exception.class)
    public void update(Long id, SaveQuestionRequest request, String ip) {
        Question existing = requireQuestion(id);
        NormalizedQuestion normalized = validateAndNormalize(request);
        Integer nextStatus = existing.getStatus() != null && existing.getStatus() == STATUS_REJECTED
                ? STATUS_PENDING
                : existing.getStatus();
        String nextRejectReason = nextStatus != null && nextStatus == STATUS_REJECTED
                ? existing.getRejectReason()
                : null;

        Question update = new Question();
        update.setId(id);
        update.setStageId(normalized.stageId);
        update.setType(normalized.type);
        update.setDifficulty(normalized.difficulty);
        update.setContent(normalized.content);
        update.setAnswer(normalized.answer);
        update.setAnalysis(normalized.analysis);
        update.setTags(normalized.tags);
        update.setStatus(nextStatus);
        update.setRejectReason(nextRejectReason);
        questionMapper.updateQuestionFields(update);
        syncOptions(id, normalized.options);
        recordLog("修改", "题目", normalized.content, ip);
    }

    /** A-Q06 删除题目（逻辑删除，不因被引用阻断） */
    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id, String ip) {
        Question existing = requireQuestion(id);
        questionMapper.deleteById(id);
        recordLog("删除", "题目", existing.getContent(), ip);
    }

    /** A-Q07 审核：通过→已上架；不通过→已驳回并写入驳回原因 */
    @Transactional(rollbackFor = Exception.class)
    public void audit(Long id, QuestionAuditRequest request, String ip) {
        Question existing = requireQuestion(id);
        if (!Integer.valueOf(STATUS_PENDING).equals(existing.getStatus())) {
            throw new BizException(ErrorCode.STATUS_TRANSITION_INVALID, "当前状态不允许审核");
        }
        boolean pass = Boolean.TRUE.equals(request.getPass());
        if (pass) {
            questionMapper.updateStatusAndReason(id, STATUS_ONLINE, null);
            recordLog("修改", "题目", existing.getContent() + "（审核通过）", ip);
        } else {
            String rejectReason = request.getRejectReason() == null ? "" : request.getRejectReason().trim();
            if (rejectReason.isEmpty()) {
                throw new BizException(ErrorCode.PARAM_INVALID, "请填写驳回原因");
            }
            if (rejectReason.length() > MAX_REJECT_REASON_LENGTH) {
                throw new BizException(ErrorCode.PARAM_INVALID, "驳回原因不能超过255个字符");
            }
            questionMapper.updateStatusAndReason(id, STATUS_REJECTED, rejectReason);
            recordLog("修改", "题目", existing.getContent() + "（审核不通过）", ip);
        }
    }

    /** A-Q08 上架 / 下架（状态矩阵：已上架→下架→已下架；已下架→上架→待审核） */
    @Transactional(rollbackFor = Exception.class)
    public void changeStatus(Long id, QuestionStatusRequest request, String ip) {
        Question existing = requireQuestion(id);
        String action = request.getAction();
        if ("off".equals(action)) {
            if (!Integer.valueOf(STATUS_ONLINE).equals(existing.getStatus())) {
                throw new BizException(ErrorCode.STATUS_TRANSITION_INVALID, "当前状态不允许下架");
            }
            questionMapper.updateStatusAndReason(id, STATUS_OFFLINE, null);
            recordLog("修改", "题目", existing.getContent() + "（下架）", ip);
        } else {
            if (!Integer.valueOf(STATUS_OFFLINE).equals(existing.getStatus())) {
                throw new BizException(ErrorCode.STATUS_TRANSITION_INVALID, "当前状态不允许上架");
            }
            questionMapper.updateStatusAndReason(id, STATUS_PENDING, null);
            recordLog("修改", "题目", existing.getContent() + "（上架）", ip);
        }
    }

    /** A-Q09 已驳回 → 重新提交 → 待审核（清空驳回原因） */
    @Transactional(rollbackFor = Exception.class)
    public void resubmit(Long id, String ip) {
        Question existing = requireQuestion(id);
        if (!Integer.valueOf(STATUS_REJECTED).equals(existing.getStatus())) {
            throw new BizException(ErrorCode.STATUS_TRANSITION_INVALID, "当前状态不允许重新提交");
        }
        questionMapper.updateStatusAndReason(id, STATUS_PENDING, null);
        recordLog("修改", "题目", existing.getContent() + "（重新提交）", ip);
    }

    /** A-Q10 批量上架 / 下架（逐题按状态矩阵校验，非法流转整批回滚） */
    @Transactional(rollbackFor = Exception.class)
    public void batchStatus(QuestionBatchStatusRequest request, String ip) {
        List<Long> ids = normalizeIds(request.getIds());
        List<Question> questions = questionMapper.selectBatchIds(ids);
        if (questions.size() != ids.size()) {
            throw new BizException(ErrorCode.NOT_FOUND, "存在题目不存在或已删除");
        }
        boolean on = "on".equals(request.getAction());
        int targetStatus = on ? STATUS_PENDING : STATUS_OFFLINE;
        for (Question question : questions) {
            if (on && !Integer.valueOf(STATUS_OFFLINE).equals(question.getStatus())) {
                throw new BizException(ErrorCode.STATUS_TRANSITION_INVALID, "存在状态不允许上架的题目");
            }
            if (!on && !Integer.valueOf(STATUS_ONLINE).equals(question.getStatus())) {
                throw new BizException(ErrorCode.STATUS_TRANSITION_INVALID, "存在状态不允许下架的题目");
            }
        }
        for (Question question : questions) {
            questionMapper.updateStatusAndReason(question.getId(), targetStatus, null);
        }
        recordLog("修改", "题目", "批量" + (on ? "上架" : "下架") + " " + ids.size() + " 道题目", ip);
    }

    /** A-Q11 批量删除（逻辑删除，不因被引用阻断） */
    @Transactional(rollbackFor = Exception.class)
    public void batchDelete(QuestionBatchIdsRequest request, String ip) {
        List<Long> ids = normalizeIds(request.getIds());
        List<Question> existing = questionMapper.selectBatchIds(ids);
        if (!existing.isEmpty()) {
            questionMapper.deleteBatchIds(ids);
        }
        recordLog("删除", "题目", "批量删除题目 " + existing.size() + " 道", ip);
    }

    // ============================
    // 查询与校验辅助（供导入/导出复用）
    // ============================

    /**
     * 构建列表 / 导出共用的筛选条件；参数不合法返回 null。
     */
    public LambdaQueryWrapper<Question> buildFilterWrapper(String keyword, Long subjectId, Long stageId,
                                                          Integer type, Integer difficulty, Integer status) {
        if (subjectId != null && subjectId <= 0) {
            return null;
        }
        if (stageId != null && stageId <= 0) {
            return null;
        }
        if (type != null && (type < TYPE_SINGLE || type > TYPE_SHORT)) {
            return null;
        }
        if (difficulty != null && (difficulty < 1 || difficulty > 3)) {
            return null;
        }
        if (status != null && status != 1 && status != 2 && status != 3 && status != 5) {
            return null;
        }
        LambdaQueryWrapper<Question> wrapper = new LambdaQueryWrapper<>();
        String trimmedKeyword = keyword == null ? "" : keyword.trim();
        if (!trimmedKeyword.isEmpty()) {
            wrapper.like(Question::getContent, trimmedKeyword);
        }
        if (subjectId != null) {
            wrapper.apply("stage_id IN (SELECT id FROM stage WHERE subject_id = {0} AND delete_flag = 0)",
                    subjectId);
        }
        if (stageId != null) {
            wrapper.eq(Question::getStageId, stageId);
        }
        if (type != null) {
            wrapper.eq(Question::getType, type);
        }
        if (difficulty != null) {
            wrapper.eq(Question::getDifficulty, difficulty);
        }
        if (status != null) {
            wrapper.eq(Question::getStatus, status);
        }
        return wrapper;
    }

    public List<QuestionStageGroup> buildStageGroups() {
        List<Subject> subjects = subjectMapper.selectList(new LambdaQueryWrapper<Subject>()
                .orderByAsc(Subject::getSortOrder)
                .orderByAsc(Subject::getId));
        List<Stage> stages = stageMapper.selectList(new LambdaQueryWrapper<Stage>()
                .orderByAsc(Stage::getSortOrder)
                .orderByAsc(Stage::getId));
        Map<Long, List<QuestionStageOption>> stagesBySubject = new HashMap<>();
        for (Stage stage : stages) {
            if (stage.getSubjectId() != null) {
                stagesBySubject.computeIfAbsent(stage.getSubjectId(), key -> new ArrayList<>())
                        .add(new QuestionStageOption(stage.getId(), stage.getName()));
            }
        }
        List<QuestionStageGroup> groups = new ArrayList<>();
        for (Subject subject : subjects) {
            List<QuestionStageOption> subjectStages = stagesBySubject.get(subject.getId());
            if (subjectStages != null && !subjectStages.isEmpty()) {
                groups.add(new QuestionStageGroup(subject.getId(), subject.getName(), subjectStages));
            }
        }
        return groups;
    }

    public String normalizeTags(String rawTags) {
        if (rawTags == null || rawTags.isBlank()) {
            return null;
        }
        Set<String> tags = new LinkedHashSet<>();
        for (String part : rawTags.split("[,，、;；]")) {
            String tag = part.trim();
            if (!tag.isEmpty()) {
                tags.add(tag);
            }
        }
        if (tags.isEmpty()) {
            return null;
        }
        String joined = String.join(",", tags);
        if (joined.length() > MAX_TAGS_LENGTH) {
            throw new BizException(ErrorCode.PARAM_INVALID, "标签总长度不能超过255个字符");
        }
        return joined;
    }

    private NormalizedQuestion validateAndNormalize(SaveQuestionRequest request) {
        Stage stage = stageMapper.selectById(request.getStageId());
        if (stage == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "所选阶段不存在或已删除");
        }
        String content = request.getContent().trim();
        if (content.isEmpty()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "请输入题目内容");
        }
        if (content.length() > MAX_CONTENT_LENGTH) {
            throw new BizException(ErrorCode.PARAM_INVALID, "题目内容不能超过2000个字符");
        }
        String analysis = normalizeOuterTrim(request.getAnalysis());
        String tags = normalizeTags(request.getTags());

        NormalizedQuestion result = new NormalizedQuestion();
        result.stageId = stage.getId();
        result.type = request.getType();
        result.difficulty = request.getDifficulty();
        result.content = content;
        result.analysis = analysis;
        result.tags = tags;

        int type = request.getType();
        if (type == TYPE_SINGLE || type == TYPE_MULTIPLE) {
            List<QuestionOptionInput> inputs = request.getOptions();
            if (inputs == null || inputs.size() < 2 || inputs.size() > 6) {
                throw new BizException(ErrorCode.PARAM_INVALID, "单选/多选题需要设置2-6个选项");
            }
            List<NormalizedOption> options = new ArrayList<>();
            int correctCount = 0;
            for (int i = 0; i < inputs.size(); i++) {
                QuestionOptionInput input = inputs.get(i);
                String optionContent = input == null || input.getContent() == null
                        ? ""
                        : input.getContent().trim();
                if (optionContent.isEmpty()) {
                    throw new BizException(ErrorCode.PARAM_INVALID,
                            "选项" + (char) ('A' + i) + "内容不能为空");
                }
                if (optionContent.length() > MAX_OPTION_LENGTH) {
                    throw new BizException(ErrorCode.PARAM_INVALID,
                            "选项" + (char) ('A' + i) + "内容不能超过500个字符");
                }
                boolean correct = Boolean.TRUE.equals(input.getCorrect());
                if (correct) {
                    correctCount++;
                }
                NormalizedOption option = new NormalizedOption();
                option.optionKey = String.valueOf((char) ('A' + i));
                option.content = optionContent;
                option.correct = correct;
                option.sortOrder = i + 1;
                options.add(option);
            }
            if (type == TYPE_SINGLE && correctCount != 1) {
                throw new BizException(ErrorCode.PARAM_INVALID, "单选题必须且只能设置1个正确答案");
            }
            if (type == TYPE_MULTIPLE && correctCount < 1) {
                throw new BizException(ErrorCode.PARAM_INVALID, "多选题至少设置1个正确答案");
            }
            result.options = options;
            result.answer = null;
        } else if (type == TYPE_JUDGE) {
            String answer = request.getAnswer() == null ? "" : request.getAnswer().trim();
            if (!"正确".equals(answer) && !"错误".equals(answer)) {
                throw new BizException(ErrorCode.PARAM_INVALID,
                        "判断题正确答案只能为「正确」或「错误」");
            }
            result.answer = answer;
            result.options = List.of();
        } else {
            result.answer = normalizeOuterTrim(request.getAnswer());
            result.options = List.of();
        }
        return result;
    }

    private void insertOptions(Long questionId, List<NormalizedOption> options) {
        for (NormalizedOption option : options) {
            QuestionOption entity = new QuestionOption();
            entity.setQuestionId(questionId);
            entity.setOptionKey(option.optionKey);
            entity.setOptionText(option.content);
            entity.setIsCorrect(option.correct ? 1 : 0);
            entity.setSortOrder(option.sortOrder);
            questionOptionMapper.insert(entity);
        }
    }

    private void syncOptions(Long questionId, List<NormalizedOption> targetOptions) {
        List<QuestionOption> existingRows = questionOptionMapper.selectAllByQuestionIdIncludingDeleted(questionId);
        Map<String, QuestionOption> rowByKey = new HashMap<>();
        for (QuestionOption row : existingRows) {
            rowByKey.put(row.getOptionKey(), row);
        }
        Set<String> targetKeys = new HashSet<>();
        for (NormalizedOption option : targetOptions) {
            targetKeys.add(option.optionKey);
            QuestionOption row = rowByKey.get(option.optionKey);
            if (row == null) {
                QuestionOption insert = new QuestionOption();
                insert.setQuestionId(questionId);
                insert.setOptionKey(option.optionKey);
                insert.setOptionText(option.content);
                insert.setIsCorrect(option.correct ? 1 : 0);
                insert.setSortOrder(option.sortOrder);
                questionOptionMapper.insert(insert);
            } else {
                row.setOptionText(option.content);
                row.setIsCorrect(option.correct ? 1 : 0);
                row.setSortOrder(option.sortOrder);
                row.setDeleteFlag(0);
                questionOptionMapper.updateOptionRow(row);
            }
        }
        for (QuestionOption row : existingRows) {
            if (!targetKeys.contains(row.getOptionKey()) && Integer.valueOf(0).equals(row.getDeleteFlag())) {
                row.setDeleteFlag(1);
                questionOptionMapper.updateOptionRow(row);
            }
        }
    }

    private Question requireQuestion(Long id) {
        Question question = questionMapper.selectById(id);
        if (question == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "题目不存在");
        }
        return question;
    }

    private List<Long> normalizeIds(List<Long> rawIds) {
        if (rawIds == null || rawIds.isEmpty()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "请选择题目");
        }
        Set<Long> ids = new LinkedHashSet<>();
        for (Long id : rawIds) {
            if (id == null || id <= 0) {
                throw new BizException(ErrorCode.PARAM_INVALID, "题目ID不合法");
            }
            ids.add(id);
        }
        return new ArrayList<>(ids);
    }

    private String normalizeOuterTrim(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private long safe(Long value) {
        return value == null ? 0L : value;
    }

    private void recordLog(String action, String targetType, String targetName, String ip) {
        LoginUser currentUser = SecurityUtils.getCurrentUser();
        operationLogService.record(currentUser.userId(), currentUser.account(), action,
                targetType, targetName, ip);
    }

    private static class NormalizedOption {
        String optionKey;
        String content;
        boolean correct;
        int sortOrder;
    }

    private static class NormalizedQuestion {
        Long stageId;
        Integer type;
        Integer difficulty;
        String content;
        String answer;
        String analysis;
        String tags;
        List<NormalizedOption> options = List.of();
    }
}
