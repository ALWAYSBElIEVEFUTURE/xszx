package com.yunshu.zhixue.modules.portal.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yunshu.zhixue.common.exception.BizException;
import com.yunshu.zhixue.common.exception.ErrorCode;
import com.yunshu.zhixue.modules.interviewbank.entity.InterviewQuestion;
import com.yunshu.zhixue.modules.interviewbank.mapper.InterviewQuestionMapper;
import com.yunshu.zhixue.modules.portal.dto.PortalDtos;
import com.yunshu.zhixue.modules.portal.entity.InterviewQuestionScore;
import com.yunshu.zhixue.modules.portal.entity.InterviewRecord;
import com.yunshu.zhixue.modules.portal.entity.InterviewReport;
import com.yunshu.zhixue.modules.portal.mapper.InterviewQuestionScoreMapper;
import com.yunshu.zhixue.modules.portal.mapper.InterviewRecordMapper;
import com.yunshu.zhixue.modules.portal.mapper.InterviewReportMapper;
import com.yunshu.zhixue.modules.portal.mapper.PortalStudentMapper;
import com.yunshu.zhixue.modules.subject.entity.Subject;
import com.yunshu.zhixue.modules.subject.mapper.SubjectMapper;
import com.yunshu.zhixue.security.SecurityUtils;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 学员端 AI 模拟面试（P-I01 ~ P-I08）。
 */
@Service
public class PortalInterviewService {

    private static final int DAILY_QUOTA = 5;
    private static final int TIMEOUT_MINUTES = 5;
    private static final List<Integer> QUESTION_COUNT_OPTIONS = List.of(3, 5, 8, 10, 15);
    private static final String SESSION_PREFIX = "interview:session:";
    private static final String QUOTA_PREFIX = "interview:quota:";
    private static final Duration SESSION_TTL = Duration.ofHours(24);
    private static final ZoneId SHANGHAI = ZoneId.of("Asia/Shanghai");
    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final String[] DIFFICULTY_LABELS = {"", "简单", "中等", "困难"};

    private final SubjectMapper subjectMapper;
    private final InterviewQuestionMapper interviewQuestionMapper;
    private final InterviewRecordMapper interviewRecordMapper;
    private final InterviewQuestionScoreMapper scoreMapper;
    private final InterviewReportMapper reportMapper;
    private final PortalStudentMapper studentMapper;
    private final StringRedisTemplate redis;
    private final ObjectMapper objectMapper;

    public PortalInterviewService(SubjectMapper subjectMapper,
                                  InterviewQuestionMapper interviewQuestionMapper,
                                  InterviewRecordMapper interviewRecordMapper,
                                  InterviewQuestionScoreMapper scoreMapper,
                                  InterviewReportMapper reportMapper,
                                  PortalStudentMapper studentMapper,
                                  StringRedisTemplate redis,
                                  ObjectMapper objectMapper) {
        this.subjectMapper = subjectMapper;
        this.interviewQuestionMapper = interviewQuestionMapper;
        this.interviewRecordMapper = interviewRecordMapper;
        this.scoreMapper = scoreMapper;
        this.reportMapper = reportMapper;
        this.studentMapper = studentMapper;
        this.redis = redis;
        this.objectMapper = objectMapper;
    }

    /** P-I01 面试配置 */
    public Map<String, Object> config() {
        Long studentId = requireLogin();
        List<Subject> subjects = subjectMapper.selectList(new LambdaQueryWrapper<Subject>()
                .orderByAsc(Subject::getSortOrder).orderByAsc(Subject::getId));
        List<Map<String, Object>> subjectItems = new ArrayList<>();
        for (Subject subject : subjects) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("subjectId", subject.getId());
            item.put("id", subject.getId());
            item.put("subjectName", subject.getName());
            item.put("name", subject.getName());
            item.put("icon", subject.getIcon() != null ? subject.getIcon() : "📚");
            subjectItems.add(item);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("subjects", subjectItems);
        result.put("difficulties", List.of(1, 2, 3));
        result.put("questionCountOptions", QUESTION_COUNT_OPTIONS);
        result.put("defaultCount", 10);
        result.put("remainingCount", remainingQuota(studentId));
        result.put("timeoutMinutes", TIMEOUT_MINUTES);
        return result;
    }

    /** P-I02 发起面试：从面试题库抽题，不足时补快照题 */
    @SuppressWarnings("unchecked")
    public Map<String, Object> startSession(PortalDtos.InterviewStartRequest request) {
        Long studentId = requireLogin();
        Long subjectId = request.subjectId();
        Integer difficulty = request.difficulty() == null ? 2 : request.difficulty();
        Integer count = request.count() == null ? 10 : request.count();
        if (subjectId == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "请选择面试学科");
        }
        Subject subject = subjectMapper.selectById(subjectId);
        if (subject == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "所选学科不存在");
        }
        if (difficulty < 1 || difficulty > 3) {
            throw new BizException(ErrorCode.PARAM_INVALID, "面试难度不合法");
        }
        if (!QUESTION_COUNT_OPTIONS.contains(count)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "面试题目数量不合法");
        }
        if (remainingQuota(studentId) <= 0) {
            throw new BizException(ErrorCode.INTERVIEW_QUOTA_EXHAUSTED, "今日AI面试次数已用完，请明天再试");
        }
        String quotaKey = quotaKey(studentId);
        Long used = redis.opsForValue().increment(quotaKey);
        if (used != null && used == 1) {
            redis.expire(quotaKey, Duration.ofDays(1));
        }

        List<InterviewQuestion> bank = interviewQuestionMapper.selectList(
                new LambdaQueryWrapper<InterviewQuestion>()
                        .eq(InterviewQuestion::getStatus, 1)
                        .eq(InterviewQuestion::getSubjectId, subjectId)
                        .eq(InterviewQuestion::getDifficulty, difficulty)
                        .orderByAsc(InterviewQuestion::getId)
                        .last("LIMIT " + count));
        if (bank.size() < count) {
            List<InterviewQuestion> more = interviewQuestionMapper.selectList(
                    new LambdaQueryWrapper<InterviewQuestion>()
                            .eq(InterviewQuestion::getStatus, 1)
                            .eq(InterviewQuestion::getSubjectId, subjectId)
                            .orderByAsc(InterviewQuestion::getId)
                            .last("LIMIT " + count));
            List<Long> existingIds = new ArrayList<>();
            for (InterviewQuestion q : bank) {
                existingIds.add(q.getId());
            }
            for (InterviewQuestion q : more) {
                if (bank.size() >= count) break;
                if (!existingIds.contains(q.getId())) {
                    bank.add(q);
                }
            }
        }
        List<Map<String, Object>> sessionQuestions = new ArrayList<>();
        int order = 1;
        for (InterviewQuestion q : bank) {
            if (order > count) break;
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("order", order++);
            item.put("questionId", q.getId());
            item.put("subjectId", q.getSubjectId());
            item.put("difficulty", q.getDifficulty());
            item.put("content", q.getContent());
            item.put("referenceAnswer", q.getReferenceAnswer());
            item.put("source", "bank");
            sessionQuestions.add(item);
        }
        while (order <= count) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("order", order++);
            item.put("questionId", null);
            item.put("subjectId", subjectId);
            item.put("difficulty", difficulty);
            item.put("content", "请结合「" + subject.getName() + "」项目经验，谈谈你在实际开发中遇到的一个技术难点及解决方案。");
            item.put("referenceAnswer", "结合具体项目场景，说明问题背景、分析过程、方案选型与落地效果。");
            item.put("source", "ai");
            sessionQuestions.add(item);
        }

        String sessionId = UUID.randomUUID().toString().replace("-", "");
        Map<String, Object> session = new LinkedHashMap<>();
        session.put("sessionId", sessionId);
        session.put("studentId", studentId);
        session.put("subjectId", subjectId);
        session.put("subjectName", subject.getName());
        session.put("difficulty", difficulty);
        session.put("questionCount", count);
        session.put("startedAt", LocalDateTime.now(ZoneOffset.UTC).toString());
        session.put("questions", sessionQuestions);
        session.put("scores", new LinkedHashMap<String, Object>());
        session.put("answers", new LinkedHashMap<String, Object>());
        session.put("durations", new LinkedHashMap<String, Object>());
        saveSession(sessionId, session);

        List<Map<String, Object>> visibleQuestions = new ArrayList<>();
        for (Map<String, Object> item : sessionQuestions) {
            Map<String, Object> view = new LinkedHashMap<>(item);
            view.remove("referenceAnswer");
            visibleQuestions.add(view);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("sessionId", sessionId);
        result.put("subjectId", subjectId);
        result.put("subjectName", subject.getName());
        result.put("difficulty", difficulty);
        result.put("questions", visibleQuestions);
        result.put("questionCount", count);
        return result;
    }

    /** P-I03 逐题评分（单题同步返回，替代 SSE 简化实现） */
    @SuppressWarnings("unchecked")
    public Map<String, Object> gradeAnswer(String sessionId, PortalDtos.InterviewGradeRequest request) {
        Long studentId = requireLogin();
        Map<String, Object> session = requireSession(sessionId, studentId);
        List<Map<String, Object>> questions = (List<Map<String, Object>>) session.get("questions");
        int order = request.order() == null ? 0 : request.order();
        if (order < 1 || order > questions.size()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "题目序号不合法");
        }
        Map<String, Object> question = questions.get(order - 1);
        String answer = request.studentAnswer() == null ? "" : request.studentAnswer().trim();
        Grade grade = scoreAnswer(answer, (String) question.get("referenceAnswer"));
        Map<String, Object> scores = (Map<String, Object>) session.get("scores");
        Map<String, Object> answers = (Map<String, Object>) session.get("answers");
        Map<String, Object> durations = (Map<String, Object>) session.get("durations");
        scores.put(String.valueOf(order), grade.score);
        answers.put(String.valueOf(order), answer);
        if (request.durationSeconds() != null) {
            durations.put(String.valueOf(order), request.durationSeconds());
        }
        saveSession(sessionId, session);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("order", order);
        result.put("score", grade.score);
        result.put("feedback", grade.feedback);
        result.put("degraded", false);
        result.put("referencePoints", grade.keyPoints);
        return result;
    }

    /** P-I04 结束面试：写入面试记录、逐题评分与报告 */
    @SuppressWarnings("unchecked")
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> finishSession(String sessionId, PortalDtos.InterviewFinishRequest request) {
        Long studentId = requireLogin();
        Map<String, Object> session = requireSession(sessionId, studentId);
        List<Map<String, Object>> questions = (List<Map<String, Object>>) session.get("questions");
        Map<String, Object> scores = (Map<String, Object>) session.get("scores");
        Map<String, Object> savedAnswers = (Map<String, Object>) session.get("answers");
        Map<String, Object> durations = (Map<String, Object>) session.get("durations");
        if (request != null && request.answers() != null) {
            for (PortalDtos.InterviewAnswerItem item : request.answers()) {
                if (item.order() == null || item.order() < 1 || item.order() > questions.size()) {
                    continue;
                }
                String key = String.valueOf(item.order());
                String answer = item.studentAnswer() == null ? "" : item.studentAnswer().trim();
                savedAnswers.put(key, answer);
                if (item.durationSeconds() != null) {
                    durations.put(key, item.durationSeconds());
                }
                if (!scores.containsKey(key)) {
                    Map<String, Object> question = questions.get(item.order() - 1);
                    Grade grade = scoreAnswer(answer, (String) question.get("referenceAnswer"));
                    scores.put(key, grade.score);
                }
            }
        }
        int count = questions.size();
        double totalScore = 0;
        int totalDuration = 0;
        int answeredCount = 0;
        for (int i = 1; i <= count; i++) {
            String key = String.valueOf(i);
            Object scoreValue = scores.get(key);
            double score = scoreValue == null ? 0 : Double.parseDouble(String.valueOf(scoreValue));
            totalScore += score;
            String answer = savedAnswers.get(key) == null ? "" : String.valueOf(savedAnswers.get(key));
            if (!answer.isBlank()) {
                answeredCount++;
            }
            Object durationValue = durations.get(key);
            if (durationValue != null) {
                totalDuration += (int) Double.parseDouble(String.valueOf(durationValue));
            }
        }
        double average = count == 0 ? 0 : totalScore / count;
        double roundedAvg = Math.round(average * 10.0) / 10.0;
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        LocalDateTime startedAt = parseDateTime((String) session.get("startedAt"), now);

        InterviewRecord record = new InterviewRecord();
        record.setStudentId(studentId);
        record.setSubjectId(Long.valueOf(String.valueOf(session.get("subjectId"))));
        record.setDifficulty(Integer.valueOf(String.valueOf(session.get("difficulty"))));
        record.setQuestionCount(count);
        record.setOverallScore(BigDecimal.valueOf(roundedAvg));
        record.setTotalDuration(totalDuration);
        record.setStartedAt(startedAt);
        record.setCompletedAt(now);
        interviewRecordMapper.insert(record);

        List<Map<String, Object>> reviewItems = new ArrayList<>();
        for (int i = 1; i <= count; i++) {
            String key = String.valueOf(i);
            Map<String, Object> question = questions.get(i - 1);
            Object scoreValue = scores.get(key);
            double score = scoreValue == null ? 0 : Double.parseDouble(String.valueOf(scoreValue));
            String answer = savedAnswers.get(key) == null ? "" : String.valueOf(savedAnswers.get(key));
            Grade grade = scoreAnswer(answer, (String) question.get("referenceAnswer"));
            String feedback = grade.feedback;
            InterviewQuestionScore row = new InterviewQuestionScore();
            row.setInterviewRecordId(record.getId());
            row.setQuestionOrder(i);
            Object qid = question.get("questionId");
            row.setQuestionId(qid == null ? null : Long.valueOf(String.valueOf(qid)));
            row.setQuestionText(String.valueOf(question.get("content")));
            row.setStudentAnswer(answer.isBlank() ? null : answer);
            row.setScore(BigDecimal.valueOf(score));
            row.setAiFeedback(feedback);
            scoreMapper.insert(row);

            Map<String, Object> review = new LinkedHashMap<>();
            review.put("order", i);
            review.put("questionText", question.get("content"));
            review.put("studentAnswer", answer);
            review.put("score", score);
            review.put("feedback", feedback);
            reviewItems.add(review);
        }

        ReportData reportData = generateReport(record, reviewItems, answeredCount, totalDuration,
                Long.valueOf(String.valueOf(session.get("subjectId"))),
                (String) session.get("subjectName"),
                Integer.valueOf(String.valueOf(session.get("difficulty"))));
        InterviewReport report = new InterviewReport();
        report.setInterviewRecordId(record.getId());
        saveReportContent(report, reportData);
        reportMapper.insert(report);

        redis.delete(SESSION_PREFIX + sessionId);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("reportId", report.getId());
        result.put("recordId", record.getId());
        result.put("overallScore", roundedAvg);
        result.put("overallHundred", Math.round(roundedAvg * 10));
        return result;
    }

    /** P-I05 面试报告详情 */
    public Map<String, Object> reportDetail(Long reportId) {
        Long studentId = requireLogin();
        InterviewReport report = reportMapper.selectById(reportId);
        if (report == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "面试报告不存在");
        }
        InterviewRecord record = interviewRecordMapper.selectById(report.getInterviewRecordId());
        if (record == null || !studentId.equals(record.getStudentId())) {
            throw new BizException(ErrorCode.NOT_FOUND, "面试报告不存在");
        }
        return buildReportPayload(report, record);
    }

    /** P-I06 重新生成报告 */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> regenerateReport(Long reportId) {
        Long studentId = requireLogin();
        InterviewReport report = reportMapper.selectById(reportId);
        if (report == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "面试报告不存在");
        }
        InterviewRecord record = interviewRecordMapper.selectById(report.getInterviewRecordId());
        if (record == null || !studentId.equals(record.getStudentId())) {
            throw new BizException(ErrorCode.NOT_FOUND, "面试报告不存在");
        }
        List<InterviewQuestionScore> scores = scoreMapper.selectList(
                new LambdaQueryWrapper<InterviewQuestionScore>()
                        .eq(InterviewQuestionScore::getInterviewRecordId, record.getId())
                        .orderByAsc(InterviewQuestionScore::getQuestionOrder));
        List<Map<String, Object>> reviews = new ArrayList<>();
        int answered = 0;
        for (InterviewQuestionScore score : scores) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("order", score.getQuestionOrder());
            item.put("questionText", score.getQuestionText());
            item.put("studentAnswer", score.getStudentAnswer() == null ? "" : score.getStudentAnswer());
            item.put("score", score.getScore() == null ? 0 : score.getScore().doubleValue());
            item.put("feedback", score.getAiFeedback());
            reviews.add(item);
            if (score.getStudentAnswer() != null && !score.getStudentAnswer().isBlank()) {
                answered++;
            }
        }
        Subject subject = subjectMapper.selectById(record.getSubjectId());
        ReportData data = generateReport(record, reviews, answered,
                record.getTotalDuration() == null ? 0 : record.getTotalDuration(),
                record.getSubjectId(), subject == null ? null : subject.getName(), record.getDifficulty());
        saveReportContent(report, data);
        reportMapper.updateById(report);
        return buildReportPayload(report, record);
    }

    /** P-I07 面试记录 */
    public Map<String, Object> records(int page, int pageSize) {
        Long studentId = requireLogin();
        if (page < 1 || pageSize < 1 || pageSize > 100) {
            throw new BizException(ErrorCode.PARAM_INVALID, "分页参数不合法");
        }
        Page<InterviewRecord> pageResult = interviewRecordMapper.selectPage(new Page<>(page, pageSize),
                new LambdaQueryWrapper<InterviewRecord>()
                        .eq(InterviewRecord::getStudentId, studentId)
                        .orderByDesc(InterviewRecord::getCompletedAt).orderByDesc(InterviewRecord::getId));
        List<InterviewRecord> records = pageResult.getRecords();
        Map<Long, Subject> subjectMap = new HashMap<>();
        Map<Long, InterviewReport> reportMap = new HashMap<>();
        List<Long> ids = new ArrayList<>();
        for (InterviewRecord record : records) {
            ids.add(record.getId());
        }
        if (!ids.isEmpty()) {
            for (InterviewReport report : reportMapper.selectList(new LambdaQueryWrapper<InterviewReport>()
                    .in(InterviewReport::getInterviewRecordId, ids))) {
                reportMap.put(report.getInterviewRecordId(), report);
            }
        }
        List<Long> subjectIds = new ArrayList<>();
        for (InterviewRecord record : records) {
            if (!subjectIds.contains(record.getSubjectId())) {
                subjectIds.add(record.getSubjectId());
            }
        }
        if (!subjectIds.isEmpty()) {
            for (Subject subject : subjectMapper.selectBatchIds(subjectIds)) {
                subjectMap.put(subject.getId(), subject);
            }
        }
        List<Map<String, Object>> list = new ArrayList<>();
        for (InterviewRecord record : records) {
            Subject subject = subjectMap.get(record.getSubjectId());
            InterviewReport report = reportMap.get(record.getId());
            double avg = record.getOverallScore() == null ? 0 : record.getOverallScore().doubleValue();
            int difficulty = record.getDifficulty() == null ? 2 : record.getDifficulty();
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", record.getId());
            item.put("recordId", record.getId());
            item.put("reportId", report == null ? null : report.getId());
            item.put("subjectId", record.getSubjectId());
            item.put("subjectName", subject == null ? null : subject.getName());
            item.put("direction", subject == null ? null : subject.getName());
            item.put("difficulty", difficultyCode(difficulty));
            item.put("difficultyNum", difficulty);
            item.put("difficultyLabel", DIFFICULTY_LABELS[difficulty]);
            item.put("questionCount", record.getQuestionCount());
            item.put("score", Math.round(avg * 10));
            item.put("overallScore", record.getOverallScore());
            item.put("averageScore", avg);
            item.put("totalDuration", record.getTotalDuration() == null ? 0 : record.getTotalDuration());
            item.put("duration", record.getTotalDuration() == null ? 0 : record.getTotalDuration());
            item.put("startTime", record.getStartedAt() == null ? "" : record.getStartedAt().toString());
            item.put("completedAt", record.getCompletedAt() == null ? "" : record.getCompletedAt().toString());
            item.put("hasReport", report != null);
            item.put("status", "completed");
            list.add(item);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("list", list);
        result.put("total", pageResult.getTotal());
        result.put("page", page);
        result.put("pageSize", pageSize);
        return result;
    }

    /** P-I08 面试统计 */
    public Map<String, Object> recordStats() {
        Long studentId = requireLogin();
        List<InterviewRecord> records = interviewRecordMapper.selectList(
                new LambdaQueryWrapper<InterviewRecord>().eq(InterviewRecord::getStudentId, studentId));
        int total = records.size();
        double sum = 0;
        double max = 0;
        int duration = 0;
        for (InterviewRecord record : records) {
            double score = record.getOverallScore() == null ? 0 : record.getOverallScore().doubleValue();
            sum += score;
            if (score > max) max = score;
            duration += record.getTotalDuration() == null ? 0 : record.getTotalDuration();
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("interviewTotal", total);
        result.put("avgScore", total == 0 ? 0 : Math.round(sum / total * 10.0) / 10.0);
        result.put("maxScore", Math.round(max * 10.0) / 10.0);
        result.put("totalDuration", duration);
        result.put("avgHundred", total == 0 ? 0 : Math.round(sum / total * 100.0));
        result.put("maxHundred", Math.round(max * 10));
        return result;
    }

    // ============================
    // 报告生成与辅助
    // ============================
    private ReportData generateReport(InterviewRecord record, List<Map<String, Object>> reviews,
                                      int answeredCount, int totalDuration, Long subjectId,
                                      String subjectName, int difficulty) {
        double avg = record.getOverallScore() == null ? 0 : record.getOverallScore().doubleValue();
        double[] offsets = {0, 0.3, -0.2, 0.2, 0.4, -0.1};
        String[] names = {"专业知识", "逻辑表达", "项目经验", "问题解决", "沟通表达", "学习潜力"};
        List<Map<String, Object>> dimensions = new ArrayList<>();
        for (int i = 0; i < names.length; i++) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("name", names[i]);
            item.put("score", Math.max(0, Math.min(10, Math.round((avg + offsets[i]) * 10) / 10.0)));
            dimensions.add(item);
        }
        List<String> strengths = new ArrayList<>();
        List<String> weaknesses = new ArrayList<>();
        List<String> suggestions = new ArrayList<>();
        if (avg >= 8) {
            strengths.add("专业基础扎实，能够准确抓住题目的核心考察点");
            strengths.add("回答条理清晰，善于结合项目经验展开说明");
            weaknesses.add("部分回答细节略多，可进一步提炼核心结论");
            suggestions.add("继续保持答题节奏，拓展高难度与架构设计类题目");
            suggestions.add("回答时采用「结论先行 + 分点展开 + 案例佐证」结构");
        } else if (avg >= 6) {
            strengths.add("对基础概念有一定掌握，能够给出基本正确的思路");
            weaknesses.add("部分回答停留在概念层面，缺少实现细节与权衡分析");
            suggestions.add("按「是什么 - 为什么 - 怎么做 - 注意事项」梳理高频面试题");
            suggestions.add("针对每道题补充真实项目案例，提升回答说服力");
        } else {
            strengths.add("已完成本次模拟面试，对自身薄弱环节有了清晰认识");
            weaknesses.add("核心知识点掌握不够牢固，回答缺少关键要点");
            suggestions.add("先系统学习对应学科的课程内容，打牢核心概念基础");
            suggestions.add("整理高频面试题清单，逐题写出答题提纲并练习");
        }
        List<Map<String, Object>> improveCards = new ArrayList<>();
        Map<String, Object> card1 = new LinkedHashMap<>();
        card1.put("icon", "📝");
        card1.put("title", "推荐题目");
        card1.put("description", "优先练习本次得分较低的同类题目，重点训练答题结构与关键要点的完整性。");
        improveCards.add(card1);
        Map<String, Object> card2 = new LinkedHashMap<>();
        card2.put("icon", "📚");
        card2.put("title", "推荐课程");
        card2.put("description", "结合当前学科学习路线，系统补齐薄弱知识点并完成课程实践。");
        improveCards.add(card2);
        Map<String, Object> card3 = new LinkedHashMap<>();
        card3.put("icon", "🎯");
        card3.put("title", "推荐再次面试");
        card3.put("description", "针对本次薄弱维度复盘后，再进行一次模拟面试检验提升效果。");
        improveCards.add(card3);

        ReportData data = new ReportData();
        data.subjectId = subjectId;
        data.subjectName = subjectName;
        data.difficulty = difficulty;
        data.difficultyLabel = DIFFICULTY_LABELS[difficulty];
        data.questionCount = reviews.size();
        data.answeredCount = answeredCount;
        data.overallScore = (int) Math.round(avg * 10);
        data.averageScore = Math.round(avg * 10) / 10.0;
        data.durationSeconds = totalDuration;
        data.dimensions = dimensions;
        data.strengths = strengths;
        data.weaknesses = weaknesses;
        data.suggestions = suggestions;
        data.improveCards = improveCards;
        data.questionReviews = reviews;
        return data;
    }

    private void saveReportContent(InterviewReport report, ReportData data) {
        try {
            report.setRadarJson(objectMapper.writeValueAsString(data.dimensions));
            report.setStrengths(objectMapper.writeValueAsString(data.strengths));
            report.setWeaknesses(objectMapper.writeValueAsString(data.weaknesses));
            report.setSuggestions(objectMapper.writeValueAsString(data.suggestions));
            Map<String, Object> extra = new LinkedHashMap<>();
            extra.put("improveCards", data.improveCards);
            extra.put("questionReviews", data.questionReviews);
            report.setImprovementCardsJson(objectMapper.writeValueAsString(extra));
        } catch (Exception ex) {
            throw new BizException(ErrorCode.INTERNAL_ERROR, "生成面试报告失败");
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> buildReportPayload(InterviewReport report, InterviewRecord record) {
        Subject subject = subjectMapper.selectById(record.getSubjectId());
        int difficulty = record.getDifficulty() == null ? 2 : record.getDifficulty();
        double avg = record.getOverallScore() == null ? 0 : record.getOverallScore().doubleValue();
        List<InterviewQuestionScore> scores = scoreMapper.selectList(
                new LambdaQueryWrapper<InterviewQuestionScore>()
                        .eq(InterviewQuestionScore::getInterviewRecordId, record.getId())
                        .orderByAsc(InterviewQuestionScore::getQuestionOrder));
        List<Map<String, Object>> questions = new ArrayList<>();
        int aiCount = 0;
        int answered = 0;
        for (InterviewQuestionScore score : scores) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("order", score.getQuestionOrder());
            item.put("questionText", score.getQuestionText());
            item.put("studentAnswer", score.getStudentAnswer() == null ? "" : score.getStudentAnswer());
            item.put("score", score.getScore() == null ? 0 : score.getScore().doubleValue());
            item.put("feedback", score.getAiFeedback());
            questions.add(item);
            if (score.getQuestionId() == null) aiCount++;
            if (score.getStudentAnswer() != null && !score.getStudentAnswer().isBlank()) answered++;
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", report.getId());
        result.put("reportId", report.getId());
        result.put("recordId", record.getId());
        result.put("subjectId", record.getSubjectId());
        result.put("subjectName", subject == null ? null : subject.getName());
        result.put("direction", subject == null ? null : subject.getName());
        result.put("difficulty", difficultyCode(difficulty));
        result.put("difficultyNum", difficulty);
        result.put("difficultyLabel", DIFFICULTY_LABELS[difficulty]);
        result.put("questionCount", record.getQuestionCount());
        result.put("answeredCount", answered);
        result.put("overallScore", Math.round(avg * 10));
        result.put("averageScore", Math.round(avg * 10) / 10.0);
        result.put("durationSeconds", record.getTotalDuration() == null ? 0 : record.getTotalDuration());
        result.put("completedAt", record.getCompletedAt() == null ? ""
                : record.getCompletedAt().atZone(ZoneOffset.UTC).withZoneSameInstant(SHANGHAI).format(TIME_FORMATTER));
        result.put("dimensions", parseJsonList(report.getRadarJson()));
        result.put("strengths", parseJsonList(report.getStrengths()));
        result.put("weaknesses", parseJsonList(report.getWeaknesses()));
        result.put("suggestions", parseJsonList(report.getSuggestions()));
        Map<String, Object> extra = parseJsonMap(report.getImprovementCardsJson());
        result.put("improveCards", extra.getOrDefault("improveCards", List.of()));
        if (questions.isEmpty() && extra.get("questionReviews") != null) {
            questions = (List<Map<String, Object>>) extra.get("questionReviews");
        }
        result.put("questionReviews", questions);
        result.put("aiCoverage", record.getQuestionCount() == null || record.getQuestionCount() == 0
                ? 0 : Math.round(aiCount * 100.0 / record.getQuestionCount()));
        // 趋势对比上一条面试
        List<InterviewRecord> previous = interviewRecordMapper.selectList(
                new LambdaQueryWrapper<InterviewRecord>()
                        .eq(InterviewRecord::getStudentId, record.getStudentId())
                        .ne(InterviewRecord::getId, record.getId())
                        .and(w -> w.lt(InterviewRecord::getCompletedAt, record.getCompletedAt())
                                .or(x -> x.eq(InterviewRecord::getCompletedAt, record.getCompletedAt())
                                        .lt(InterviewRecord::getId, record.getId())))
                        .orderByDesc(InterviewRecord::getCompletedAt)
                        .orderByDesc(InterviewRecord::getId)
                        .last("LIMIT 1"));
        if (previous.isEmpty() || previous.get(0).getOverallScore() == null) {
            result.put("trendDelta", null);
        } else {
            double diff = avg - previous.get(0).getOverallScore().doubleValue();
            result.put("trendDelta", Math.round(diff * 10) / 10.0);
        }
        return result;
    }

    private List<Object> parseJsonList(String json) {
        if (json == null || json.isBlank()) return new ArrayList<>();
        try {
            return objectMapper.readValue(json, List.class);
        } catch (Exception ex) {
            return new ArrayList<>();
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> parseJsonMap(String json) {
        if (json == null || json.isBlank()) return new HashMap<>();
        try {
            return objectMapper.readValue(json, Map.class);
        } catch (Exception ex) {
            return new HashMap<>();
        }
    }

    private Grade scoreAnswer(String answer, String reference) {
        Grade grade = new Grade();
        if (answer == null) answer = "";
        String text = answer.trim();
        if (text.isEmpty()) {
            grade.score = 0;
            grade.feedback = "本题未作答（或作答超时），建议先梳理该题核心思路，再尝试完整作答。";
            grade.keyPoints = List.of("结合题干要点作答", "补充关键实现细节");
            return grade;
        }
        int length = text.length();
        double score = 4;
        if (length >= 15) score += 1;
        if (length >= 50) score += 1.5;
        if (length >= 120) score += 1.5;
        if (length >= 220) score += 1;
        List<String> keyPoints = new ArrayList<>();
        if (reference != null && !reference.isBlank()) {
            String lowerText = text.toLowerCase();
            String[] tokens = reference.toLowerCase().split("[\\s,，。；;、:：()（）*`]+");
            int hits = 0;
            for (String token : tokens) {
                if (token.length() >= 2) {
                    boolean hit = lowerText.contains(token);
                    if (hit && keyPoints.size() < 4) {
                        keyPoints.add("✓ 提到：" + token);
                        hits++;
                    }
                }
            }
            score += Math.min(2, hits * 0.5);
            if (keyPoints.isEmpty()) {
                keyPoints.add("围绕参考要点展开回答");
                keyPoints.add("补充项目实践案例");
            }
        }
        if (length < 8) score -= 1;
        int finalScore = (int) Math.max(0, Math.min(10, Math.round(score)));
        grade.score = finalScore;
        grade.feedback = finalScore >= 8 ? "回答完整、重点突出，能够结合原理和实际场景展开，表现很好。"
                : finalScore >= 6 ? "回答基本正确，核心思路清晰，建议补充关键实现细节和注意事项。"
                : finalScore > 0 ? "回答方向正确但不够完整，建议围绕考察要点分点作答，并补充实践案例。"
                : "本题得分较低，建议课后系统复习相关知识点，整理答题框架后再次练习。";
        grade.keyPoints = keyPoints;
        return grade;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> requireSession(String sessionId, Long studentId) {
        String json = redis.opsForValue().get(SESSION_PREFIX + sessionId);
        if (json == null) {
            throw new BizException(ErrorCode.INTERVIEW_SESSION_EXPIRED, "面试会话不存在或已过期");
        }
        try {
            Map<String, Object> session = objectMapper.readValue(json, Map.class);
            Object owner = session.get("studentId");
            if (owner == null || !String.valueOf(studentId).equals(String.valueOf(owner))) {
                throw new BizException(ErrorCode.NOT_FOUND, "面试会话不存在或已过期");
            }
            return session;
        } catch (BizException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new BizException(ErrorCode.INTERVIEW_SESSION_EXPIRED, "面试会话不存在或已过期");
        }
    }

    private void saveSession(String sessionId, Map<String, Object> session) {
        try {
            redis.opsForValue().set(SESSION_PREFIX + sessionId, objectMapper.writeValueAsString(session), SESSION_TTL);
        } catch (Exception ex) {
            throw new BizException(ErrorCode.INTERNAL_ERROR, "保存面试会话失败");
        }
    }

    private int remainingQuota(Long studentId) {
        String value = redis.opsForValue().get(quotaKey(studentId));
        int used = 0;
        if (value != null) {
            try {
                used = Integer.parseInt(value);
            } catch (NumberFormatException ignored) {
                used = 0;
            }
        }
        return Math.max(0, DAILY_QUOTA - used);
    }

    private String quotaKey(Long studentId) {
        return QUOTA_PREFIX + studentId + ":" + LocalDate.now(SHANGHAI).format(DateTimeFormatter.BASIC_ISO_DATE);
    }

    private LocalDateTime parseDateTime(String text, LocalDateTime fallback) {
        if (text == null) return fallback;
        try {
            return LocalDateTime.parse(text);
        } catch (Exception ex) {
            return fallback;
        }
    }

    private String difficultyCode(int difficulty) {
        return switch (difficulty) {
            case 1 -> "easy";
            case 3 -> "hard";
            default -> "medium";
        };
    }

    private Long requireLogin() {
        return SecurityUtils.getCurrentUser().userId();
    }

    private static class Grade {
        int score;
        String feedback;
        List<String> keyPoints = new ArrayList<>();
    }

    private static class ReportData {
        Long subjectId;
        String subjectName;
        int difficulty;
        String difficultyLabel;
        int questionCount;
        int answeredCount;
        int overallScore;
        double averageScore;
        int durationSeconds;
        List<Map<String, Object>> dimensions;
        List<String> strengths;
        List<String> weaknesses;
        List<String> suggestions;
        List<Map<String, Object>> improveCards;
        List<Map<String, Object>> questionReviews;
    }
}
