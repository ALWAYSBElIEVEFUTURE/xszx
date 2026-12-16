package com.yunshu.zhixue.modules.portal.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.yunshu.zhixue.common.exception.BizException;
import com.yunshu.zhixue.common.exception.ErrorCode;
import com.yunshu.zhixue.modules.portal.dto.PortalDtos;
import com.yunshu.zhixue.modules.portal.entity.PracticeRecord;
import com.yunshu.zhixue.modules.portal.entity.WrongQuestion;
import com.yunshu.zhixue.modules.portal.mapper.PracticeRecordMapper;
import com.yunshu.zhixue.modules.portal.mapper.WrongQuestionMapper;
import com.yunshu.zhixue.modules.question.entity.Question;
import com.yunshu.zhixue.modules.question.entity.QuestionOption;
import com.yunshu.zhixue.modules.question.mapper.QuestionMapper;
import com.yunshu.zhixue.modules.question.mapper.QuestionOptionMapper;
import com.yunshu.zhixue.modules.subject.entity.Stage;
import com.yunshu.zhixue.modules.subject.entity.Subject;
import com.yunshu.zhixue.modules.subject.mapper.StageMapper;
import com.yunshu.zhixue.modules.subject.mapper.SubjectMapper;
import com.yunshu.zhixue.security.SecurityUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 学员端刷题与错题本（P-P01/P-P02/P-W01~P-W05）。
 */
@Service
public class PortalPracticeService {

    private static final int STATUS_ONLINE = 1;
    private static final int MAX_COUNT = 50;
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final QuestionMapper questionMapper;
    private final QuestionOptionMapper optionMapper;
    private final StageMapper stageMapper;
    private final SubjectMapper subjectMapper;
    private final PracticeRecordMapper practiceRecordMapper;
    private final WrongQuestionMapper wrongQuestionMapper;

    public PortalPracticeService(QuestionMapper questionMapper,
                                 QuestionOptionMapper optionMapper,
                                 StageMapper stageMapper,
                                 SubjectMapper subjectMapper,
                                 PracticeRecordMapper practiceRecordMapper,
                                 WrongQuestionMapper wrongQuestionMapper) {
        this.questionMapper = questionMapper;
        this.optionMapper = optionMapper;
        this.stageMapper = stageMapper;
        this.subjectMapper = subjectMapper;
        this.practiceRecordMapper = practiceRecordMapper;
        this.wrongQuestionMapper = wrongQuestionMapper;
    }

    // ============================
    // P-P01 开始练习 / 组卷
    // ============================
    public Map<String, Object> startPractice(PortalDtos.PracticeStartRequest request) {
        Long studentId = requireLogin();
        String source = request.source() == null ? "" : request.source().trim();
        int mode = request.mode() == null ? 1 : request.mode();
        if (mode != 1 && mode != 2) {
            throw new BizException(ErrorCode.PARAM_INVALID, "练习模式不合法");
        }
        int count = request.count() == null ? MAX_COUNT : request.count();
        if (count < 1 || count > MAX_COUNT) {
            throw new BizException(ErrorCode.PARAM_INVALID, "题量需在1-50之间");
        }
        List<Question> questions = new ArrayList<>();
        String title = "综合练习";

        if ("question".equals(source)) {
            if (request.questionId() == null) {
                throw new BizException(ErrorCode.PARAM_INVALID, "缺少题目ID");
            }
            Question question = questionMapper.selectById(request.questionId());
            if (question == null || question.getStatus() == null || question.getStatus() != STATUS_ONLINE) {
                throw new BizException(ErrorCode.NOT_FOUND, "题目不存在或已下架");
            }
            questions.add(question);
            Stage stage = question.getStageId() == null ? null : stageMapper.selectById(question.getStageId());
            title = stage != null ? stage.getName() + "练习" : "单题练习";
        } else if ("wrong_redo".equals(source) || (request.ids() != null && !request.ids().isEmpty())) {
            title = "错题重做";
            List<WrongQuestion> wrongs;
            if (request.ids() != null && !request.ids().isEmpty()) {
                wrongs = wrongQuestionMapper.selectList(new LambdaQueryWrapper<WrongQuestion>()
                        .eq(WrongQuestion::getStudentId, studentId)
                        .in(WrongQuestion::getId, request.ids()));
            } else {
                wrongs = wrongQuestionMapper.selectList(new LambdaQueryWrapper<WrongQuestion>()
                        .eq(WrongQuestion::getStudentId, studentId)
                        .eq(WrongQuestion::getStatus, 1)
                        .orderByDesc(WrongQuestion::getLastWrongAt));
            }
            List<Long> ids = new ArrayList<>();
            for (WrongQuestion wrong : wrongs) {
                ids.add(wrong.getQuestionId());
            }
            if (!ids.isEmpty()) {
                questions = questionMapper.selectList(new LambdaQueryWrapper<Question>()
                        .eq(Question::getStatus, STATUS_ONLINE)
                        .in(Question::getId, ids));
            }
        } else {
            LambdaQueryWrapper<Question> wrapper = new LambdaQueryWrapper<>();
            wrapper.eq(Question::getStatus, STATUS_ONLINE);
            if (request.stageId() != null) {
                wrapper.eq(Question::getStageId, request.stageId());
                Stage stage = stageMapper.selectById(request.stageId());
                title = stage != null ? stage.getName() + "练习" : "阶段练习";
            } else if (request.subjectId() != null) {
                wrapper.apply("stage_id IN (SELECT id FROM stage WHERE subject_id = {0} AND delete_flag = 0)",
                        request.subjectId());
                Subject subject = subjectMapper.selectById(request.subjectId());
                title = subject != null ? subject.getName() : "学科练习";
            }
            Integer type = normalizeType(request.type());
            if (request.type() != null && type == null) {
                throw new BizException(ErrorCode.PARAM_INVALID, "题型不合法");
            }
            if (type != null) {
                wrapper.eq(Question::getType, type);
            }
            if (request.difficulty() != null) {
                if (request.difficulty() < 1 || request.difficulty() > 3) {
                    throw new BizException(ErrorCode.PARAM_INVALID, "难度不合法");
                }
                wrapper.eq(Question::getDifficulty, request.difficulty());
            }
            wrapper.orderByAsc(Question::getId).last("LIMIT " + count);
            questions = questionMapper.selectList(wrapper);
        }

        if (questions.isEmpty()) {
            throw new BizException(ErrorCode.QUESTION_POOL_INSUFFICIENT, "可出题数量不足");
        }
        if (!"question".equals(source) && !"wrong_redo".equals(source)) {
            questions = new ArrayList<>(questions.subList(0, Math.min(questions.size(), count)));
        }
        if (mode == 2) {
            Collections.shuffle(questions);
        }
        Map<Long, Stage> stageMap = new HashMap<>();
        Map<Long, Subject> subjectMap = new HashMap<>();
        Set<Long> stageIds = new LinkedHashSet<>();
        for (Question q : questions) {
            if (q.getStageId() != null) {
                stageIds.add(q.getStageId());
            }
        }
        if (!stageIds.isEmpty()) {
            for (Stage stage : stageMapper.selectBatchIds(stageIds)) {
                stageMap.put(stage.getId(), stage);
            }
            Set<Long> subjectIds = new LinkedHashSet<>();
            for (Stage stage : stageMap.values()) {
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
        Map<Long, List<QuestionOption>> optionMap = loadOptionsForQuestions(questions);
        List<Map<String, Object>> items = new ArrayList<>();
        for (Question q : questions) {
            Stage stage = q.getStageId() == null ? null : stageMap.get(q.getStageId());
            Subject subject = stage == null ? null : subjectMap.get(stage.getSubjectId());
            items.add(buildFullQuestion(q, stage, subject, optionMap.getOrDefault(q.getId(), List.of())));
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("practiceId", request.practiceId() == null || request.practiceId().isBlank()
                ? UUID.randomUUID().toString().replace("-", "") : request.practiceId());
        result.put("title", title);
        result.put("questions", items);
        return result;
    }

    // ============================
    // P-P02 提交作答
    // ============================
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> submitPractice(String practiceId, PortalDtos.PracticeSubmitRequest request) {
        Long studentId = requireLogin();
        if (request.answers() == null || request.answers().isEmpty()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "作答内容不能为空");
        }
        int mode = request.mode() == null ? 1 : request.mode();
        if (mode != 1 && mode != 2) {
            throw new BizException(ErrorCode.PARAM_INVALID, "练习模式不合法");
        }
        List<Map<String, Object>> results = new ArrayList<>();
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        for (PortalDtos.PracticeAnswerItem item : request.answers()) {
            if (item.questionId() == null) {
                continue;
            }
            Question question = questionMapper.selectById(item.questionId());
            if (question == null) {
                throw new BizException(ErrorCode.NOT_FOUND, "作答中包含不存在的题目，请重新开始练习");
            }
            List<QuestionOption> options = optionMapper.selectList(new LambdaQueryWrapper<QuestionOption>()
                    .eq(QuestionOption::getQuestionId, question.getId())
                    .orderByAsc(QuestionOption::getSortOrder).orderByAsc(QuestionOption::getOptionKey));
            GradeResult grade = grade(question, options, item.answer());
            Long questionId = question.getId();

            PracticeRecord record = new PracticeRecord();
            record.setStudentId(studentId);
            record.setQuestionId(questionId);
            record.setMode(mode);
            record.setIsCorrect(grade.correct ? 1 : 0);
            record.setDurationSeconds(item.durationSeconds());
            record.setPracticedAt(now);
            practiceRecordMapper.insert(record);

            upsertWrongBook(studentId, questionId, grade, item.answer(), now);

            Map<String, Object> result = new LinkedHashMap<>();
            result.put("questionId", questionId);
            result.put("type", typeCode(question.getType()));
            result.put("isCorrect", grade.correct);
            result.put("score", grade.correct ? 10 : 0);
            result.put("answer", grade.correctAnswer);
            result.put("analysis", question.getAnalysis());
            if (question.getType() != null && question.getType() == 4) {
                Map<String, Object> feedback = new LinkedHashMap<>();
                feedback.put("score", grade.score);
                feedback.put("feedback", grade.feedback);
                feedback.put("keyPoints", grade.keyPoints);
                feedback.put("reference", question.getAnswer() == null ? "暂无参考答案" : question.getAnswer());
                result.put("aiFeedback", feedback);
                result.put("score", grade.score);
                result.put("isCorrect", grade.score >= 6);
                result.put("degraded", false);
            }
            results.add(result);
        }
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("practiceId", practiceId);
        response.put("results", results);
        return response;
    }

    // ============================
    // P-W01 ~ P-W05 错题本
    // ============================
    public Map<String, Object> wrongStats() {
        Long studentId = requireLogin();
        List<WrongQuestion> wrongs = wrongQuestionMapper.selectList(
                new LambdaQueryWrapper<WrongQuestion>().eq(WrongQuestion::getStudentId, studentId));
        int total = wrongs.size();
        int toReview = 0;
        int mastered = 0;
        for (WrongQuestion wrong : wrongs) {
            if (wrong.getStatus() != null && wrong.getStatus() == 2) {
                mastered++;
            } else {
                toReview++;
            }
        }
        List<WrongQuestion> top = new ArrayList<>(wrongs);
        top.sort((a, b) -> Integer.compare(b.getErrorCount() == null ? 0 : b.getErrorCount(),
                a.getErrorCount() == null ? 0 : a.getErrorCount()));
        Map<Long, Question> questionMap = loadQuestionsByIds(top.stream()
                .map(WrongQuestion::getQuestionId).toList());
        List<Map<String, Object>> top3 = new ArrayList<>();
        for (int i = 0; i < Math.min(3, top.size()); i++) {
            WrongQuestion wrong = top.get(i);
            Question q = questionMap.get(wrong.getQuestionId());
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("questionId", wrong.getQuestionId());
            item.put("content", q == null ? "" : q.getContent());
            item.put("errorCount", wrong.getErrorCount());
            top3.add(item);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("total", total);
        result.put("toReviewCount", toReview);
        result.put("masteredCount", mastered);
        result.put("masteryRate", total == 0 ? 0 : Math.round(mastered * 100.0 / total));
        result.put("top3", top3);
        return result;
    }

    public Map<String, Object> wrongList(Integer status, String type, Integer days, String sort,
                                         int page, int pageSize) {
        Long studentId = requireLogin();
        if (page < 1 || pageSize < 1 || pageSize > 100) {
            throw new BizException(ErrorCode.PARAM_INVALID, "分页参数不合法");
        }
        LambdaQueryWrapper<WrongQuestion> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(WrongQuestion::getStudentId, studentId);
        if (status != null) {
            if (status != 1 && status != 2) {
                throw new BizException(ErrorCode.PARAM_INVALID, "错题状态不合法");
            }
            wrapper.eq(WrongQuestion::getStatus, status);
        }
        if (days != null && days > 0) {
            wrapper.ge(WrongQuestion::getLastWrongAt, LocalDateTime.now(ZoneOffset.UTC).minusDays(days));
        }
        if ("count".equalsIgnoreCase(sort)) {
            wrapper.orderByDesc(WrongQuestion::getErrorCount).orderByDesc(WrongQuestion::getId);
        } else {
            wrapper.orderByDesc(WrongQuestion::getLastWrongAt).orderByDesc(WrongQuestion::getId);
        }
        Page<WrongQuestion> pageResult = wrongQuestionMapper.selectPage(new Page<>(page, pageSize), wrapper);
        List<WrongQuestion> records = pageResult.getRecords();
        Map<Long, Question> questionMap = loadQuestionsByIds(records.stream()
                .map(WrongQuestion::getQuestionId).toList());
        Map<Long, List<QuestionOption>> optionMap = new HashMap<>();
        if (!questionMap.isEmpty()) {
            for (QuestionOption option : optionMapper.selectList(new LambdaQueryWrapper<QuestionOption>()
                    .in(QuestionOption::getQuestionId, new ArrayList<>(questionMap.keySet()))
                    .orderByAsc(QuestionOption::getSortOrder))) {
                optionMap.computeIfAbsent(option.getQuestionId(), k -> new ArrayList<>()).add(option);
            }
        }
        Map<Long, Stage> stageMap = new HashMap<>();
        Map<Long, Subject> subjectMap = new HashMap<>();
        Set<Long> stageIds = new HashSet<>();
        for (Question q : questionMap.values()) {
            if (q.getStageId() != null) {
                stageIds.add(q.getStageId());
            }
        }
        if (!stageIds.isEmpty()) {
            for (Stage stage : stageMapper.selectBatchIds(stageIds)) {
                stageMap.put(stage.getId(), stage);
            }
            Set<Long> subjectIds = new HashSet<>();
            for (Stage stage : stageMap.values()) {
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
        List<Map<String, Object>> list = new ArrayList<>();
        for (WrongQuestion wrong : records) {
            Question q = questionMap.get(wrong.getQuestionId());
            if (q == null) {
                continue;
            }
            Stage stage = q.getStageId() == null ? null : stageMap.get(q.getStageId());
            Subject subject = stage == null ? null : subjectMap.get(stage.getSubjectId());
            List<QuestionOption> options = optionMap.getOrDefault(q.getId(), List.of());
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", String.valueOf(wrong.getId()));
            item.put("questionId", String.valueOf(q.getId()));
            item.put("subject", q.getContent());
            item.put("type", typeCode(q.getType()));
            item.put("difficulty", difficultyCode(q.getDifficulty()));
            item.put("catalogName", stage == null ? null : stage.getName());
            item.put("subjectName", subject == null ? null : subject.getName());
            item.put("options", buildOptionsForPractice(options));
            item.put("analysis", q.getAnalysis());
            item.put("wrongCount", wrong.getErrorCount());
            item.put("lastWrongTime", wrong.getLastWrongAt() == null ? ""
                    : wrong.getLastWrongAt().format(DATE_TIME));
            item.put("lastWrongAt", wrong.getLastWrongAt() == null ? null : wrong.getLastWrongAt().toString());
            item.put("yourAnswer", wrong.getLastAnswer());
            item.put("correctAnswer", correctAnswerText(q, options));
            item.put("status", wrong.getStatus() != null && wrong.getStatus() == 2 ? "mastered" : "pending");
            item.put("correctedCount", wrong.getCorrectedCount());
            list.add(item);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("list", list);
        result.put("total", pageResult.getTotal());
        result.put("page", page);
        result.put("pageSize", pageSize);
        return result;
    }

    @Transactional(rollbackFor = Exception.class)
    public void markMastered(Long id) {
        Long studentId = requireLogin();
        WrongQuestion wrong = wrongQuestionMapper.selectById(id);
        if (wrong == null || !studentId.equals(wrong.getStudentId())) {
            throw new BizException(ErrorCode.NOT_FOUND, "错题不存在");
        }
        if (wrong.getStatus() != null && wrong.getStatus() == 2) {
            throw new BizException(ErrorCode.STATUS_TRANSITION_INVALID, "该错题已掌握");
        }
        WrongQuestion update = new WrongQuestion();
        update.setId(id);
        update.setStatus(2);
        wrongQuestionMapper.updateById(update);
    }

    @Transactional(rollbackFor = Exception.class)
    public void removeWrong(Long id) {
        Long studentId = requireLogin();
        WrongQuestion wrong = wrongQuestionMapper.selectById(id);
        if (wrong == null || !studentId.equals(wrong.getStudentId())) {
            throw new BizException(ErrorCode.NOT_FOUND, "错题不存在");
        }
        wrongQuestionMapper.deleteById(id);
    }

    // ============================
    // 练习题库（含答案与解析，仅供学员端登录后练习使用）
    // ============================
    public List<Map<String, Object>> practicePool() {
        List<Question> questions = questionMapper.selectList(new LambdaQueryWrapper<Question>()
                .eq(Question::getStatus, STATUS_ONLINE).orderByAsc(Question::getId));
        Map<Long, List<QuestionOption>> optionMap = loadOptionsForQuestions(questions);
        Map<Long, Stage> stageMap = new HashMap<>();
        Map<Long, Subject> subjectMap = new HashMap<>();
        Set<Long> stageIds = new LinkedHashSet<>();
        for (Question q : questions) {
            if (q.getStageId() != null) {
                stageIds.add(q.getStageId());
            }
        }
        if (!stageIds.isEmpty()) {
            for (Stage stage : stageMapper.selectBatchIds(stageIds)) {
                stageMap.put(stage.getId(), stage);
            }
            Set<Long> subjectIds = new LinkedHashSet<>();
            for (Stage stage : stageMap.values()) {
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
        List<Map<String, Object>> result = new ArrayList<>();
        for (Question q : questions) {
            Stage stage = q.getStageId() == null ? null : stageMap.get(q.getStageId());
            Subject subject = stage == null ? null : subjectMap.get(stage.getSubjectId());
            result.add(buildFullQuestion(q, stage, subject, optionMap.getOrDefault(q.getId(), List.of())));
        }
        return result;
    }

    // ============================
    // 评分与辅助
    // ============================
    private void upsertWrongBook(Long studentId, Long questionId, GradeResult grade,
                                 Object rawAnswer, LocalDateTime now) {
        WrongQuestion existing = wrongQuestionMapper.selectIncludingDeleted(studentId, questionId);
        String answerSnapshot = answerToString(rawAnswer);
        if (!grade.correct) {
            if (existing == null) {
                WrongQuestion wrong = new WrongQuestion();
                wrong.setStudentId(studentId);
                wrong.setQuestionId(questionId);
                wrong.setErrorCount(1);
                wrong.setCorrectedCount(0);
                wrong.setStatus(1);
                wrong.setLastWrongAt(now);
                wrong.setLastAnswer(answerSnapshot);
                wrongQuestionMapper.insert(wrong);
            } else {
                wrongQuestionMapper.updateWrongAgain(existing.getId(), now, answerSnapshot);
            }
        } else if (existing != null && existing.getDeleteFlag() != null && existing.getDeleteFlag() == 0) {
            wrongQuestionMapper.updateCorrected(existing.getId());
        }
    }

    private GradeResult grade(Question question, List<QuestionOption> options, Object rawAnswer) {
        GradeResult result = new GradeResult();
        result.correctAnswer = correctAnswerText(question, options);
        int type = question.getType() == null ? 0 : question.getType();
        if (type == 1 || type == 2) {
            Set<String> correctKeys = new LinkedHashSet<>();
            for (QuestionOption option : options) {
                if (option.getIsCorrect() != null && option.getIsCorrect() == 1) {
                    correctKeys.add(option.getOptionKey().toUpperCase());
                }
            }
            Set<String> userKeys = parseKeys(rawAnswer);
            result.correct = new HashSet<>(userKeys).equals(new HashSet<>(correctKeys))
                    && !userKeys.isEmpty();
        } else if (type == 3) {
            String expected = question.getAnswer() == null ? "" : question.getAnswer().trim();
            String actual = normalizeJudge(String.valueOf(rawAnswer == null ? "" : rawAnswer));
            result.correct = !expected.isEmpty() && expected.equals(actual);
        } else if (type == 4) {
            String answer = rawAnswer == null ? "" : String.valueOf(rawAnswer).trim();
            String reference = question.getAnswer() == null ? "" : question.getAnswer();
            int score = gradeShortAnswer(answer, reference);
            result.score = score;
            result.correct = score >= 6;
            result.feedback = score >= 8 ? "回答完整、要点覆盖较好，继续保持。"
                    : score >= 6 ? "回答基本正确，建议补充关键实现细节。"
                    : answer.isEmpty() ? "未作答，未能获得分数。"
                    : "回答不够完整，建议结合参考答案补充核心要点。";
        }
        return result;
    }

    private int gradeShortAnswer(String answer, String reference) {
        if (answer.isEmpty()) {
            return 0;
        }
        int score = 4;
        int length = answer.length();
        if (length >= 15) score += 1;
        if (length >= 50) score += 1;
        if (length >= 120) score += 2;
        if (length >= 220) score += 1;
        if (reference != null && !reference.isBlank()) {
            String lowerAnswer = answer.toLowerCase();
            String lowerRef = reference.toLowerCase();
            int hits = 0;
            String[] tokens = lowerRef.split("[\\s,，。；;、:：()（）]+");
            for (String token : tokens) {
                if (token.length() >= 2 && lowerAnswer.contains(token)) {
                    hits++;
                }
            }
            score += Math.min(2, hits);
        }
        return Math.max(0, Math.min(10, score));
    }

    private Set<String> parseKeys(Object rawAnswer) {
        Set<String> keys = new LinkedHashSet<>();
        if (rawAnswer == null) {
            return keys;
        }
        if (rawAnswer instanceof Collection<?> collection) {
            for (Object item : collection) {
                keys.addAll(parseKeys(item));
            }
            return keys;
        }
        String text = String.valueOf(rawAnswer).trim().toUpperCase();
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (ch >= 'A' && ch <= 'F') {
                keys.add(String.valueOf(ch));
            }
        }
        return keys;
    }

    private String normalizeJudge(String raw) {
        String text = raw.trim();
        return switch (text) {
            case "正确", "对", "是", "√", "T", "true", "True", "TRUE", "1", "0" -> {
                if ("0".equals(text)) yield "错误";
                if ("1".equals(text)) yield "正确";
                yield "正确";
            }
            case "错误", "错", "否", "×", "F", "false", "False", "FALSE" -> "错误";
            default -> text;
        };
    }

    private String answerToString(Object rawAnswer) {
        if (rawAnswer == null) {
            return null;
        }
        if (rawAnswer instanceof Collection<?> collection) {
            List<String> parts = new ArrayList<>();
            for (Object item : collection) {
                parts.add(String.valueOf(item));
            }
            return String.join(",", parts);
        }
        return String.valueOf(rawAnswer);
    }

    private String correctAnswerText(Question question, List<QuestionOption> options) {
        int type = question.getType() == null ? 0 : question.getType();
        if (type == 1 || type == 2) {
            List<String> keys = new ArrayList<>();
            for (QuestionOption option : options) {
                if (option.getIsCorrect() != null && option.getIsCorrect() == 1) {
                    keys.add(option.getOptionKey());
                }
            }
            return String.join(",", keys);
        }
        return question.getAnswer();
    }

    private Map<String, Object> buildFullQuestion(Question q, Stage stage, Subject subject,
                                                  List<QuestionOption> options) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("id", q.getId());
        item.put("subject", q.getContent());
        item.put("content", q.getContent());
        item.put("type", typeCode(q.getType()));
        item.put("typeNum", q.getType());
        item.put("difficulty", difficultyCode(q.getDifficulty()));
        item.put("difficultyNum", q.getDifficulty());
        item.put("catalogId", stage == null ? null : String.valueOf(stage.getId()));
        item.put("stageId", stage == null ? null : stage.getId());
        item.put("catalogName", stage == null ? null : stage.getName());
        item.put("stageName", stage == null ? null : stage.getName());
        item.put("subjectId", subject == null ? null : subject.getId());
        item.put("subjectName", subject == null ? null : subject.getName());
        item.put("tags", splitTags(q.getTags()));
        List<Map<String, Object>> practiceOptions = buildOptionsForPractice(options);
        if (q.getType() != null && q.getType() == 3 && practiceOptions.isEmpty()) {
            String answerText = q.getAnswer() == null ? "" : q.getAnswer().trim();
            Map<String, Object> right = new LinkedHashMap<>();
            right.put("id", "a");
            right.put("key", "A");
            right.put("content", "正确");
            right.put("text", "正确");
            right.put("correct", "正确".equals(answerText));
            Map<String, Object> wrong = new LinkedHashMap<>();
            wrong.put("id", "b");
            wrong.put("key", "B");
            wrong.put("content", "错误");
            wrong.put("text", "错误");
            wrong.put("correct", "错误".equals(answerText));
            practiceOptions.add(right);
            practiceOptions.add(wrong);
        }
        item.put("options", practiceOptions);
        item.put("answer", q.getAnswer());
        item.put("analysis", q.getAnalysis());
        item.put("status", "published");
        long done = practiceRecordMapper.countByQuestion(q.getId());
        item.put("doneCount", done);
        item.put("accuracyRate", 0);
        return item;
    }

    private List<Map<String, Object>> buildOptionsForPractice(List<QuestionOption> options) {
        List<Map<String, Object>> result = new ArrayList<>();
        for (QuestionOption option : options) {
            Map<String, Object> opt = new LinkedHashMap<>();
            opt.put("id", option.getOptionKey() == null ? "" : option.getOptionKey().toLowerCase());
            opt.put("key", option.getOptionKey());
            opt.put("content", option.getOptionText());
            opt.put("text", option.getOptionText());
            opt.put("correct", option.getIsCorrect() != null && option.getIsCorrect() == 1);
            result.add(opt);
        }
        return result;
    }

    private List<String> splitTags(String tags) {
        List<String> result = new ArrayList<>();
        if (tags == null || tags.isBlank()) {
            return result;
        }
        for (String part : tags.split("[,，、;；]")) {
            if (!part.trim().isEmpty()) {
                result.add(part.trim());
            }
        }
        return result;
    }

    private String typeCode(Integer type) {
        if (type == null) return "short";
        return switch (type) {
            case 1 -> "single";
            case 2 -> "multiple";
            case 3 -> "judge";
            default -> "short";
        };
    }

    private Integer normalizeType(Object type) {
        if (type == null) {
            return null;
        }
        if (type instanceof Number number) {
            int value = number.intValue();
            return value >= 1 && value <= 4 ? value : null;
        }
        return switch (String.valueOf(type).trim().toLowerCase()) {
            case "1", "single", "单选", "单选题" -> 1;
            case "2", "multiple", "多选", "多选题" -> 2;
            case "3", "judge", "判断", "判断题" -> 3;
            case "4", "short", "简答", "简答题" -> 4;
            default -> null;
        };
    }

    private String difficultyCode(Integer difficulty) {
        if (difficulty == null) return "medium";
        return switch (difficulty) {
            case 1 -> "easy";
            case 3 -> "hard";
            default -> "medium";
        };
    }

    private Long requireLogin() {
        return SecurityUtils.getCurrentUser().userId();
    }

    private Map<Long, Question> loadQuestionsByIds(Collection<Long> ids) {
        Map<Long, Question> map = new HashMap<>();
        if (ids == null || ids.isEmpty()) {
            return map;
        }
        for (Question q : questionMapper.selectBatchIds(ids)) {
            map.put(q.getId(), q);
        }
        return map;
    }

    private Map<Long, List<QuestionOption>> loadOptionsForQuestions(List<Question> questions) {
        Map<Long, List<QuestionOption>> map = new HashMap<>();
        if (questions.isEmpty()) {
            return map;
        }
        List<Long> ids = new ArrayList<>();
        for (Question q : questions) {
            ids.add(q.getId());
        }
        for (QuestionOption option : optionMapper.selectList(new LambdaQueryWrapper<QuestionOption>()
                .in(QuestionOption::getQuestionId, ids)
                .orderByAsc(QuestionOption::getSortOrder).orderByAsc(QuestionOption::getOptionKey))) {
            map.computeIfAbsent(option.getQuestionId(), k -> new ArrayList<>()).add(option);
        }
        return map;
    }

    private static class GradeResult {
        boolean correct;
        int score;
        String correctAnswer;
        String feedback;
        List<String> keyPoints = new ArrayList<>();
    }
}
