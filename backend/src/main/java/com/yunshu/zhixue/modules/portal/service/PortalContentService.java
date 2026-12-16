package com.yunshu.zhixue.modules.portal.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.yunshu.zhixue.common.exception.BizException;
import com.yunshu.zhixue.common.exception.ErrorCode;
import com.yunshu.zhixue.modules.course.entity.Course;
import com.yunshu.zhixue.modules.course.mapper.CourseMapper;
import com.yunshu.zhixue.modules.portal.entity.InterviewRecord;
import com.yunshu.zhixue.modules.portal.entity.PortalStudent;
import com.yunshu.zhixue.modules.portal.entity.RouteCourseCompletion;
import com.yunshu.zhixue.modules.portal.mapper.InterviewRecordMapper;
import com.yunshu.zhixue.modules.portal.mapper.PortalStudentMapper;
import com.yunshu.zhixue.modules.portal.mapper.PracticeRecordMapper;
import com.yunshu.zhixue.modules.portal.mapper.RouteCourseCompletionMapper;
import com.yunshu.zhixue.modules.question.entity.Question;
import com.yunshu.zhixue.modules.question.entity.QuestionOption;
import com.yunshu.zhixue.modules.question.mapper.QuestionMapper;
import com.yunshu.zhixue.modules.question.mapper.QuestionOptionMapper;
import com.yunshu.zhixue.modules.route.dto.RouteCourseViewRow;
import com.yunshu.zhixue.modules.route.entity.LearningRoute;
import com.yunshu.zhixue.modules.route.entity.RouteCourse;
import com.yunshu.zhixue.modules.route.mapper.LearningRouteMapper;
import com.yunshu.zhixue.modules.route.mapper.RouteCourseMapper;
import com.yunshu.zhixue.modules.subject.entity.Stage;
import com.yunshu.zhixue.modules.subject.entity.Subject;
import com.yunshu.zhixue.modules.subject.mapper.StageMapper;
import com.yunshu.zhixue.modules.subject.mapper.SubjectMapper;
import com.yunshu.zhixue.modules.portal.entity.PracticeRecord;
import com.yunshu.zhixue.security.LoginUser;
import com.yunshu.zhixue.security.SecurityUtils;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 学员端公开内容与学习路线业务（P-H01/P-H02/P-B01~P-B04/P-R01~P-R03）。
 */
@Service
public class PortalContentService {

    private static final int QUESTION_STATUS_ONLINE = 1;
    private static final int STAGE_STATUS_ENABLED = 1;
    private static final int ROUTE_STATUS_ENABLED = 1;
    private static final ZoneId SHANGHAI = ZoneId.of("Asia/Shanghai");
    private static final DateTimeFormatter MONTH_DAY = DateTimeFormatter.ofPattern("MM-dd");

    private final SubjectMapper subjectMapper;
    private final StageMapper stageMapper;
    private final QuestionMapper questionMapper;
    private final QuestionOptionMapper questionOptionMapper;
    private final PracticeRecordMapper practiceRecordMapper;
    private final PortalStudentMapper studentMapper;
    private final InterviewRecordMapper interviewRecordMapper;
    private final LearningRouteMapper routeMapper;
    private final RouteCourseMapper routeCourseMapper;
    private final CourseMapper courseMapper;
    private final RouteCourseCompletionMapper completionMapper;

    public PortalContentService(SubjectMapper subjectMapper,
                                StageMapper stageMapper,
                                QuestionMapper questionMapper,
                                QuestionOptionMapper questionOptionMapper,
                                PracticeRecordMapper practiceRecordMapper,
                                PortalStudentMapper studentMapper,
                                InterviewRecordMapper interviewRecordMapper,
                                LearningRouteMapper routeMapper,
                                RouteCourseMapper routeCourseMapper,
                                CourseMapper courseMapper,
                                RouteCourseCompletionMapper completionMapper) {
        this.subjectMapper = subjectMapper;
        this.stageMapper = stageMapper;
        this.questionMapper = questionMapper;
        this.questionOptionMapper = questionOptionMapper;
        this.practiceRecordMapper = practiceRecordMapper;
        this.studentMapper = studentMapper;
        this.interviewRecordMapper = interviewRecordMapper;
        this.routeMapper = routeMapper;
        this.routeCourseMapper = routeCourseMapper;
        this.courseMapper = courseMapper;
        this.completionMapper = completionMapper;
    }

    // ============================
    // P-H01 / P-H02 / P-H03 首页
    // ============================
    public Map<String, Object> platformStats() {
        long studentCount = studentMapper.selectCount(new LambdaQueryWrapper<PortalStudent>());
        long questionCount = questionMapper.selectCount(new LambdaQueryWrapper<Question>()
                .eq(Question::getStatus, QUESTION_STATUS_ONLINE));
        long interviewCount = interviewRecordMapper.selectCount(new LambdaQueryWrapper<InterviewRecord>());
        long goodCount = interviewRecordMapper.selectCount(new LambdaQueryWrapper<InterviewRecord>()
                .ge(InterviewRecord::getOverallScore, new BigDecimal("8.0")));
        int goodRate = interviewCount == 0 ? 0
                : (int) Math.round(goodCount * 100.0 / interviewCount);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("studentCount", studentCount);
        result.put("questionCount", questionCount);
        result.put("interviewCount", interviewCount);
        result.put("goodRate", goodRate);
        return result;
    }

    public List<Map<String, Object>> hotStages() {
        List<Subject> subjects = listActiveSubjects();
        Map<Long, Subject> subjectMap = new HashMap<>();
        for (Subject subject : subjects) {
            subjectMap.put(subject.getId(), subject);
        }
        List<Stage> stages = stageMapper.selectList(new LambdaQueryWrapper<Stage>()
                .eq(Stage::getStatus, STAGE_STATUS_ENABLED)
                .orderByAsc(Stage::getSortOrder).orderByAsc(Stage::getId));
        List<Question> onlineQuestions = questionMapper.selectList(new LambdaQueryWrapper<Question>()
                .select(Question::getStageId)
                .eq(Question::getStatus, QUESTION_STATUS_ONLINE));
        Map<Long, Long> countByStage = new HashMap<>();
        for (Question question : onlineQuestions) {
            if (question.getStageId() != null) {
                countByStage.merge(question.getStageId(), 1L, Long::sum);
            }
        }
        List<Map<String, Object>> result = new ArrayList<>();
        for (Stage stage : stages) {
            Subject subject = subjectMap.get(stage.getSubjectId());
            if (subject == null) {
                continue;
            }
            long count = countByStage.getOrDefault(stage.getId(), 0L);
            if (count <= 0) {
                continue;
            }
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("stageId", stage.getId());
            item.put("subjectId", subject.getId());
            item.put("subjectName", subject.getName());
            item.put("stageName", stage.getName());
            item.put("icon", stage.getIcon() != null && !stage.getIcon().isBlank()
                    ? stage.getIcon() : (subject.getIcon() != null ? subject.getIcon() : "📚"));
            item.put("questionCount", count);
            result.add(item);
        }
        result.sort((a, b) -> Long.compare((Long) b.get("questionCount"), (Long) a.get("questionCount")));
        return result.size() > 8 ? new ArrayList<>(result.subList(0, 8)) : result;
    }

    public Map<String, Object> learningOverview() {
        Long studentId = requireLoginUserId();
        PortalStudent student = studentMapper.selectById(studentId);
        long totalPractice = practiceRecordMapper.selectCount(new LambdaQueryWrapper<PracticeRecord>()
                .eq(PracticeRecord::getStudentId, studentId));
        int accuracyRate = practiceRecordMapper.selectAccuracyRate(studentId);
        long consecutiveDays = calcConsecutiveDays(studentId);

        LocalDate today = LocalDate.now(SHANGHAI);
        Map<LocalDate, Long> countByDay = new HashMap<>();
        for (Map<String, Object> row : practiceRecordMapper.selectDailyCounts(studentId)) {
            LocalDate day = toLocalDate(row.get("day"));
            Long count = toLong(row.get("total"));
            if (day != null) {
                countByDay.put(day, count);
            }
        }
        List<Map<String, Object>> weekTrend = new ArrayList<>();
        for (int i = 6; i >= 0; i--) {
            LocalDate day = today.minusDays(i);
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("date", day.format(MONTH_DAY));
            item.put("count", countByDay.getOrDefault(day, 0L));
            weekTrend.add(item);
        }
        Map<String, Object> learningStats = new LinkedHashMap<>();
        learningStats.put("consecutiveDays", consecutiveDays);
        learningStats.put("accuracyRate", accuracyRate);
        learningStats.put("totalPracticeCount", totalPractice);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("learningStats", learningStats);
        result.put("weekTrend", weekTrend);
        result.put("todayCount", countByDay.getOrDefault(today, 0L));
        result.put("guideFinished", student != null && student.getGuideFinished() != null
                && student.getGuideFinished() == 1);
        return result;
    }

    // ============================
    // P-B01 ~ P-B04 题库浏览
    // ============================
    public List<Map<String, Object>> listSubjects() {
        List<Subject> subjects = listActiveSubjects();
        List<Stage> allStages = stageMapper.selectList(new LambdaQueryWrapper<Stage>()
                .eq(Stage::getStatus, STAGE_STATUS_ENABLED)
                .orderByAsc(Stage::getSortOrder).orderByAsc(Stage::getId));
        Map<Long, Long> countByStage = publishedCountByStage();
        Map<Long, List<Stage>> stagesBySubject = new HashMap<>();
        for (Stage stage : allStages) {
            stagesBySubject.computeIfAbsent(stage.getSubjectId(), k -> new ArrayList<>()).add(stage);
        }
        List<Map<String, Object>> result = new ArrayList<>();
        for (Subject subject : subjects) {
            List<Stage> subjectStages = stagesBySubject.getOrDefault(subject.getId(), List.of());
            List<Map<String, Object>> stageItems = new ArrayList<>();
            for (Stage stage : subjectStages) {
                Map<String, Object> s = new LinkedHashMap<>();
                long count = countByStage.getOrDefault(stage.getId(), 0L);
                s.put("id", stage.getId());
                s.put("name", stage.getName());
                s.put("icon", stage.getIcon() != null && !stage.getIcon().isBlank()
                        ? stage.getIcon() : "📂");
                s.put("sortOrder", stage.getSortOrder());
                s.put("count", count);
                s.put("questionCount", count);
                stageItems.add(s);
            }
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", subject.getId());
            item.put("name", subject.getName());
            item.put("icon", subject.getIcon() != null ? subject.getIcon() : "📚");
            item.put("description", subject.getDescription());
            item.put("themeColor", subject.getThemeColor());
            item.put("sortOrder", subject.getSortOrder());
            item.put("stageCount", stageItems.size());
            item.put("stages", stageItems);
            item.put("catalogs", stageItems);
            result.add(item);
        }
        return result;
    }

    public List<Map<String, Object>> listStages(Long subjectId) {
        if (subjectMapper.selectById(subjectId) == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "学科不存在");
        }
        Map<Long, Long> countByStage = publishedCountByStage();
        List<Stage> stages = stageMapper.selectList(new LambdaQueryWrapper<Stage>()
                .eq(Stage::getSubjectId, subjectId)
                .eq(Stage::getStatus, STAGE_STATUS_ENABLED)
                .orderByAsc(Stage::getSortOrder).orderByAsc(Stage::getId));
        List<Map<String, Object>> result = new ArrayList<>();
        for (Stage stage : stages) {
            Map<String, Object> s = new LinkedHashMap<>();
            long count = countByStage.getOrDefault(stage.getId(), 0L);
            s.put("id", stage.getId());
            s.put("name", stage.getName());
            s.put("icon", stage.getIcon());
            s.put("sortOrder", stage.getSortOrder());
            s.put("questionCount", count);
            s.put("count", count);
            result.add(s);
        }
        return result;
    }

    public Map<String, Object> listQuestions(Long subjectId, Long stageId, Integer type,
                                             Integer difficulty, String keyword, int page, int pageSize) {
        if (page < 1 || pageSize < 1 || pageSize > 100) {
            throw new BizException(ErrorCode.PARAM_INVALID, "分页参数不合法");
        }
        if (type != null && (type < 1 || type > 4)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "题型参数不合法");
        }
        if (difficulty != null && (difficulty < 1 || difficulty > 3)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "难度参数不合法");
        }
        LambdaQueryWrapper<Question> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(Question::getStatus, QUESTION_STATUS_ONLINE);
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
        if (keyword != null && !keyword.trim().isEmpty()) {
            wrapper.like(Question::getContent, keyword.trim());
        }
        wrapper.orderByDesc(Question::getId);
        Page<Question> pageResult = questionMapper.selectPage(new Page<>(page, pageSize), wrapper);
        List<Question> records = pageResult.getRecords();
        Map<Long, Stage> stageMap = new HashMap<>();
        Map<Long, Subject> subjectMap = new HashMap<>();
        Set<Long> stageIds = new LinkedHashSet<>();
        for (Question q : records) {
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
        boolean loggedIn = SecurityUtils.getCurrentUserOrNull() != null;
        Long studentId = loggedIn ? SecurityUtils.getCurrentUser().userId() : null;
        List<Map<String, Object>> list = new ArrayList<>();
        for (Question q : records) {
            Stage stage = stageMap.get(q.getStageId());
            Subject subject = stage == null ? null : subjectMap.get(stage.getSubjectId());
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", q.getId());
            item.put("type", q.getType());
            item.put("difficulty", q.getDifficulty());
            item.put("content", q.getContent());
            item.put("subjectId", subject == null ? null : subject.getId());
            item.put("subjectName", subject == null ? null : subject.getName());
            item.put("stageId", stage == null ? null : stage.getId());
            item.put("stageName", stage == null ? null : stage.getName());
            item.put("tags", q.getTags());
            long doneCount = practiceRecordMapper.countByQuestion(q.getId());
            long doneForStudent = studentId == null ? 0
                    : practiceRecordMapper.countStudentDone(studentId, q.getId());
            long correctForStudent = studentId == null ? 0
                    : practiceRecordMapper.countStudentCorrect(studentId, q.getId());
            item.put("doneCount", doneCount);
            item.put("accuracyRate", doneForStudent > 0
                    ? Math.round(correctForStudent * 100.0 / doneForStudent) : 0);
            list.add(item);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("list", list);
        result.put("total", pageResult.getTotal());
        result.put("page", page);
        result.put("pageSize", pageSize);
        return result;
    }

    public Map<String, Object> questionDetail(Long id) {
        Question q = questionMapper.selectById(id);
        if (q == null || q.getStatus() == null || q.getStatus() != QUESTION_STATUS_ONLINE) {
            throw new BizException(ErrorCode.NOT_FOUND, "题目不存在或已下架");
        }
        Stage stage = q.getStageId() == null ? null : stageMapper.selectById(q.getStageId());
        Subject subject = stage == null ? null : subjectMapper.selectById(stage.getSubjectId());
        List<QuestionOption> optionRows = questionOptionMapper.selectList(
                new LambdaQueryWrapper<QuestionOption>()
                        .eq(QuestionOption::getQuestionId, id)
                        .orderByAsc(QuestionOption::getSortOrder)
                        .orderByAsc(QuestionOption::getOptionKey));
        LoginUser currentUser = SecurityUtils.getCurrentUserOrNull();
        Long studentId = currentUser == null ? null : currentUser.userId();
        List<Map<String, Object>> options = new ArrayList<>();
        for (QuestionOption option : optionRows) {
            Map<String, Object> opt = new LinkedHashMap<>();
            opt.put("key", option.getOptionKey());
            opt.put("optionKey", option.getOptionKey());
            opt.put("text", option.getOptionText());
            opt.put("content", option.getOptionText());
            options.add(opt);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", q.getId());
        result.put("type", q.getType());
        result.put("difficulty", q.getDifficulty());
        result.put("content", q.getContent());
        result.put("subjectId", subject == null ? null : subject.getId());
        result.put("subjectName", subject == null ? null : subject.getName());
        result.put("stageId", stage == null ? null : stage.getId());
        result.put("stageName", stage == null ? null : stage.getName());
        result.put("tags", q.getTags());
        result.put("options", options);
        if (studentId != null) {
            result.put("answer", q.getAnswer());
            result.put("analysis", q.getAnalysis());
            result.put("inWrongBook", false);
        }
        return result;
    }

    // ============================
    // P-R01 ~ P-R03 学习路线
    // ============================
    public List<Map<String, Object>> listRoutes() {
        Long studentId = requireLoginUserId();
        Set<Long> completedRouteCourseIds = new HashSet<>(
                completionMapper.selectCompletedRouteCourseIds(studentId));
        List<Subject> subjects = listActiveSubjects();
        List<LearningRoute> routes = routeMapper.selectList(new LambdaQueryWrapper<LearningRoute>()
                .eq(LearningRoute::getStatus, ROUTE_STATUS_ENABLED)
                .orderByAsc(LearningRoute::getId));
        List<RouteCourseViewRow> allRows = routeCourseMapper.selectAllActiveCourseRows();
        Map<Long, List<RouteCourseViewRow>> rowsByRoute = new HashMap<>();
        Map<Long, Map<Long, LocalDateTime>> completionTimeByRoute = new HashMap<>();
        for (RouteCourseViewRow row : allRows) {
            rowsByRoute.computeIfAbsent(row.getRouteId(), k -> new ArrayList<>()).add(row);
        }
        // 每条路线的完成时间：从 route_course_completion 关联 route_course
        List<RouteCourse> activeRouteCourses = routeCourseMapper.selectList(
                new LambdaQueryWrapper<RouteCourse>());
        Map<Long, RouteCourse> rcById = new HashMap<>();
        for (RouteCourse rc : activeRouteCourses) {
            rcById.put(rc.getId(), rc);
        }
        List<RouteCourseCompletion> completions = completionMapper.selectList(
                new LambdaQueryWrapper<RouteCourseCompletion>()
                        .eq(RouteCourseCompletion::getStudentId, studentId));
        for (RouteCourseCompletion completion : completions) {
            RouteCourse rc = rcById.get(completion.getRouteCourseId());
            if (rc != null && completion.getCompletedAt() != null) {
                Map<Long, LocalDateTime> map = completionTimeByRoute
                        .computeIfAbsent(rc.getRouteId(), k -> new HashMap<>());
                LocalDateTime old = map.get(rc.getRouteId());
                if (old == null || completion.getCompletedAt().isAfter(old)) {
                    map.put(rc.getRouteId(), completion.getCompletedAt());
                }
            }
        }
        Map<Long, List<LearningRoute>> routesBySubject = new HashMap<>();
        for (LearningRoute route : routes) {
            routesBySubject.computeIfAbsent(route.getSubjectId(), k -> new ArrayList<>()).add(route);
        }
        List<Map<String, Object>> result = new ArrayList<>();
        for (Subject subject : subjects) {
            List<LearningRoute> subjectRoutes = routesBySubject.getOrDefault(subject.getId(), List.of());
            List<Map<String, Object>> routeItems = new ArrayList<>();
            Set<Long> subjectCourseIds = new LinkedHashSet<>();
            Set<Long> subjectCompletedIds = new LinkedHashSet<>();
            for (LearningRoute route : new ArrayList<>(subjectRoutes)) {
                List<RouteCourseViewRow> rows = rowsByRoute.getOrDefault(route.getId(), List.of());
                Set<Long> courseIds = new LinkedHashSet<>();
                Set<Long> completedIds = new LinkedHashSet<>();
                for (RouteCourseViewRow row : rows) {
                    courseIds.add(row.getCourseId());
                    if (completedRouteCourseIds.contains(matchingRouteCourseId(
                            activeRouteCourses, route.getId(), row.getCourseId()))) {
                        completedIds.add(row.getCourseId());
                    }
                }
                subjectCourseIds.addAll(courseIds);
                subjectCompletedIds.addAll(completedIds);
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("id", route.getId());
                item.put("name", route.getName());
                item.put("targetEducation", route.getTargetEducation());
                item.put("description", route.getDescription());
                item.put("courseCount", rows.size());
                item.put("completedCourseCount", completedIds.size());
                item.put("progress", progress(completedIds.size(), rows.size()));
                LocalDateTime last = completionTimeByRoute
                        .getOrDefault(route.getId(), Map.of()).get(route.getId());
                item.put("lastCompletedAt", last == null ? null : last.toString());
                routeItems.add(item);
            }
            routeItems.sort(Comparator.comparing((Map<String, Object> m) ->
                    (String) (m.get("lastCompletedAt") == null ? "" : m.get("lastCompletedAt")),
                    Comparator.reverseOrder()));
            Map<String, Object> node = new LinkedHashMap<>();
            node.put("subjectId", subject.getId());
            node.put("subjectName", subject.getName());
            node.put("subjectIcon", subject.getIcon() != null ? subject.getIcon() : "📚");
            node.put("routeCount", routeItems.size());
            node.put("courseCount", subjectCourseIds.size());
            node.put("completedCourseCount", subjectCompletedIds.size());
            node.put("progress", progress(subjectCompletedIds.size(), subjectCourseIds.size()));
            node.put("routes", routeItems);
            result.add(node);
        }
        return result;
    }

    private Long matchingRouteCourseId(List<RouteCourse> activeRouteCourses,
                                       Long routeId, Long courseId) {
        for (RouteCourse rc : activeRouteCourses) {
            if (routeId.equals(rc.getRouteId()) && courseId.equals(rc.getCourseId())) {
                return rc.getId();
            }
        }
        return -1L;
    }

    public Map<String, Object> routeDetail(Long id) {
        Long studentId = requireLoginUserId();
        LearningRoute route = routeMapper.selectById(id);
        if (route == null || route.getStatus() == null || route.getStatus() != ROUTE_STATUS_ENABLED) {
            throw new BizException(ErrorCode.NOT_FOUND, "学习路线不存在或未启用");
        }
        List<RouteCourse> routeCourses = routeCourseMapper.selectList(new LambdaQueryWrapper<RouteCourse>()
                .eq(RouteCourse::getRouteId, id)
                .orderByAsc(RouteCourse::getSortOrder).orderByAsc(RouteCourse::getCourseId));
        Set<Long> completedRouteCourseIds = new HashSet<>(
                completionMapper.selectCompletedRouteCourseIds(studentId));
        Set<Long> courseIds = new LinkedHashSet<>();
        for (RouteCourse rc : routeCourses) {
            courseIds.add(rc.getCourseId());
        }
        Map<Long, Course> courseMap = new HashMap<>();
        if (!courseIds.isEmpty()) {
            for (Course course : courseMapper.selectBatchIds(courseIds)) {
                courseMap.put(course.getId(), course);
            }
        }
        List<Map<String, Object>> courses = new ArrayList<>();
        for (RouteCourse rc : routeCourses) {
            Course course = courseMap.get(rc.getCourseId());
            if (course == null) {
                continue;
            }
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("routeCourseId", rc.getId());
            item.put("courseId", course.getId());
            item.put("name", course.getName());
            item.put("bvid", course.getBvid());
            item.put("durationMinutes", course.getDurationMinutes());
            item.put("source", course.getSource());
            item.put("coverUrl", course.getCoverUrl());
            item.put("link", course.getLink());
            item.put("completed", completedRouteCourseIds.contains(rc.getId()));
            item.put("sortOrder", rc.getSortOrder());
            courses.add(item);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", route.getId());
        result.put("name", route.getName());
        result.put("subjectId", route.getSubjectId());
        result.put("targetEducation", route.getTargetEducation());
        result.put("description", route.getDescription());
        result.put("courses", courses);
        return result;
    }

    public Map<String, Object> completeRouteCourse(Long routeCourseId, Long courseId) {
        Long studentId = requireLoginUserId();
        RouteCourse rc = routeCourseMapper.selectById(routeCourseId);
        if (rc == null || !rc.getCourseId().equals(courseId)) {
            throw new BizException(ErrorCode.NOT_FOUND, "路线课程不存在或不属于该路线");
        }
        LearningRoute route = routeMapper.selectById(rc.getRouteId());
        if (route == null || route.getStatus() == null || route.getStatus() != ROUTE_STATUS_ENABLED) {
            throw new BizException(ErrorCode.PARAM_INVALID, "学习路线未启用");
        }
        RouteCourseCompletion existing = completionMapper.selectIncludingDeleted(studentId, routeCourseId);
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        if (existing == null) {
            RouteCourseCompletion completion = new RouteCourseCompletion();
            completion.setStudentId(studentId);
            completion.setRouteCourseId(routeCourseId);
            completion.setCompletedAt(now);
            completionMapper.insert(completion);
        } else if (existing.getDeleteFlag() != null && existing.getDeleteFlag() == 1) {
            completionMapper.restoreCompletion(existing.getId(), now);
        }
        List<RouteCourseViewRow> rows = routeCourseMapper.selectActiveCourseRowsByRouteId(rc.getRouteId());
        Set<Long> completedIds = new HashSet<>(completionMapper.selectCompletedRouteCourseIds(studentId));
        long completed = 0;
        for (RouteCourse row : routeCourseMapper.selectList(new LambdaQueryWrapper<RouteCourse>()
                .eq(RouteCourse::getRouteId, rc.getRouteId()))) {
            if (completedIds.contains(row.getId())) {
                completed++;
            }
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("courseCount", rows.size());
        result.put("completedCourseCount", completed);
        result.put("progress", progress(completed, rows.size()));
        return result;
    }

    // ============================
    // 辅助
    // ============================
    private List<Subject> listActiveSubjects() {
        return subjectMapper.selectList(new LambdaQueryWrapper<Subject>()
                .orderByAsc(Subject::getSortOrder).orderByAsc(Subject::getId));
    }

    private Map<Long, Long> publishedCountByStage() {
        List<Question> online = questionMapper.selectList(new LambdaQueryWrapper<Question>()
                .select(Question::getStageId)
                .eq(Question::getStatus, QUESTION_STATUS_ONLINE));
        Map<Long, Long> counts = new HashMap<>();
        for (Question q : online) {
            if (q.getStageId() != null) {
                counts.merge(q.getStageId(), 1L, Long::sum);
            }
        }
        return counts;
    }

    private Long requireLoginUserId() {
        LoginUser user = SecurityUtils.getCurrentUser();
        return user.userId();
    }

    private int progress(long completed, long total) {
        return total <= 0 ? 0 : (int) Math.round(completed * 100.0 / total);
    }

    private long calcConsecutiveDays(Long studentId) {
        List<LocalDate> days = new ArrayList<>();
        for (Map<String, Object> row : practiceRecordMapper.selectAllDailyCounts(studentId)) {
            LocalDate day = toLocalDate(row.get("day"));
            if (day != null) {
                days.add(day);
            }
        }
        if (days.isEmpty()) {
            return 0;
        }
        Set<LocalDate> daySet = new HashSet<>(days);
        LocalDate cursor = LocalDate.now(SHANGHAI);
        if (!daySet.contains(cursor)) {
            cursor = cursor.minusDays(1);
        }
        long count = 0;
        while (daySet.contains(cursor)) {
            count++;
            cursor = cursor.minusDays(1);
        }
        return count;
    }

    private LocalDate toLocalDate(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof java.sql.Date date) {
            return date.toLocalDate();
        }
        if (value instanceof LocalDate date) {
            return date;
        }
        if (value instanceof LocalDateTime dateTime) {
            return dateTime.toLocalDate();
        }
        String text = String.valueOf(value);
        try {
            return LocalDate.parse(text.length() > 10 ? text.substring(0, 10) : text);
        } catch (Exception ex) {
            return null;
        }
    }

    private Long toLong(Object value) {
        if (value == null) {
            return 0L;
        }
        if (value instanceof Number number) {
            return number.longValue();
        }
        try {
            return Long.parseLong(String.valueOf(value));
        } catch (NumberFormatException ex) {
            return 0L;
        }
    }
}
