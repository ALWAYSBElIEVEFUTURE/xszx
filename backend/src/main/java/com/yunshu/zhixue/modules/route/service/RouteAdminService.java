package com.yunshu.zhixue.modules.route.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.yunshu.zhixue.common.exception.BizException;
import com.yunshu.zhixue.common.exception.ErrorCode;
import com.yunshu.zhixue.modules.course.entity.Course;
import com.yunshu.zhixue.modules.course.mapper.CourseMapper;
import com.yunshu.zhixue.modules.course.mapper.CourseSubjectMapper;
import com.yunshu.zhixue.modules.route.dto.AddRouteCoursesResponse;
import com.yunshu.zhixue.modules.route.dto.RouteCandidateCourse;
import com.yunshu.zhixue.modules.route.dto.RouteCandidateGroup;
import com.yunshu.zhixue.modules.route.dto.RouteCourseCandidatesResponse;
import com.yunshu.zhixue.modules.route.dto.RouteCourseIdsRequest;
import com.yunshu.zhixue.modules.route.dto.RouteCourseItem;
import com.yunshu.zhixue.modules.route.dto.RouteCoursePreviewItem;
import com.yunshu.zhixue.modules.route.dto.RouteCourseViewRow;
import com.yunshu.zhixue.modules.route.dto.RouteCreatedResponse;
import com.yunshu.zhixue.modules.route.dto.RouteDetailResponse;
import com.yunshu.zhixue.modules.route.dto.RouteListItem;
import com.yunshu.zhixue.modules.route.dto.RouteSubjectOption;
import com.yunshu.zhixue.modules.route.dto.SaveRouteRequest;
import com.yunshu.zhixue.modules.route.dto.RouteStatusRequest;
import com.yunshu.zhixue.modules.route.entity.LearningRoute;
import com.yunshu.zhixue.modules.route.entity.RouteCourse;
import com.yunshu.zhixue.modules.route.mapper.LearningRouteMapper;
import com.yunshu.zhixue.modules.route.mapper.RouteCourseMapper;
import com.yunshu.zhixue.modules.subject.entity.Subject;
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
 * 学习路线管理业务（A-R01 ~ A-R11）。
 */
@Service
public class RouteAdminService {

    private static final int STATUS_ENABLED = 1;
    private static final int PREVIEW_COURSE_LIMIT = 4;
    private static final String OTHER_SUBJECT_NAME = "其他学科";
    private static final String FALLBACK_ICON = "🗺️";

    private final LearningRouteMapper routeMapper;
    private final RouteCourseMapper routeCourseMapper;
    private final SubjectMapper subjectMapper;
    private final CourseMapper courseMapper;
    private final CourseSubjectMapper courseSubjectMapper;
    private final OperationLogService operationLogService;

    public RouteAdminService(LearningRouteMapper routeMapper,
                             RouteCourseMapper routeCourseMapper,
                             SubjectMapper subjectMapper,
                             CourseMapper courseMapper,
                             CourseSubjectMapper courseSubjectMapper,
                             OperationLogService operationLogService) {
        this.routeMapper = routeMapper;
        this.routeCourseMapper = routeCourseMapper;
        this.subjectMapper = subjectMapper;
        this.courseMapper = courseMapper;
        this.courseSubjectMapper = courseSubjectMapper;
        this.operationLogService = operationLogService;
    }

    /** A-R01 路线卡片列表（全量返回，按 id 倒序） */
    public List<RouteListItem> listRoutes() {
        List<LearningRoute> routes = routeMapper.selectList(new LambdaQueryWrapper<LearningRoute>()
                .orderByDesc(LearningRoute::getId));
        if (routes.isEmpty()) {
            return List.of();
        }
        Map<Long, Subject> subjectMap = loadSubjectMap();
        List<RouteCourseViewRow> courseRows = routeCourseMapper.selectAllActiveCourseRows();
        Map<Long, List<RouteCourseViewRow>> rowsByRoute = new HashMap<>();
        for (RouteCourseViewRow row : courseRows) {
            rowsByRoute.computeIfAbsent(row.getRouteId(), key -> new ArrayList<>()).add(row);
        }

        List<RouteListItem> items = new ArrayList<>(routes.size());
        for (LearningRoute route : routes) {
            Subject subject = subjectMap.get(route.getSubjectId());
            List<RouteCourseViewRow> rows = rowsByRoute.getOrDefault(route.getId(), List.of());
            long totalDuration = 0;
            List<RouteCoursePreviewItem> preview = new ArrayList<>();
            for (int i = 0; i < rows.size(); i++) {
                RouteCourseViewRow row = rows.get(i);
                totalDuration += row.getDurationMinutes() == null ? 0 : row.getDurationMinutes();
                if (i < PREVIEW_COURSE_LIMIT) {
                    preview.add(new RouteCoursePreviewItem(row.getCourseId(), row.getName(),
                            row.getBvid(), row.getDurationMinutes()));
                }
            }
            items.add(new RouteListItem(
                    route.getId(),
                    route.getName(),
                    resolveIcon(route, subject),
                    route.getSubjectId(),
                    subject == null ? null : subject.getName(),
                    route.getTargetEducation(),
                    route.getDescription(),
                    route.getStatus(),
                    statusLabel(route.getStatus()),
                    rows.size(),
                    totalDuration,
                    preview
            ));
        }
        return items;
    }

    /** A-R02 新建路线基本信息（不含课程，返回路线 id） */
    @Transactional(rollbackFor = Exception.class)
    public RouteCreatedResponse createRoute(SaveRouteRequest request, String ip) {
        Subject subject = requireActiveSubject(request.getSubjectId());
        String name = request.getName().trim();
        LearningRoute route = new LearningRoute();
        route.setName(name);
        route.setSubjectId(subject.getId());
        route.setStatus(request.getStatus() == null ? STATUS_ENABLED : request.getStatus());
        route.setIcon(resolveRequestIcon(request.getIcon(), subject));
        route.setTargetEducation(normalizeNullable(request.getTargetEducation()));
        route.setDescription(normalizeNullable(request.getDescription()));
        routeMapper.insert(route);
        recordLog("新增", "学习路线", name, ip);
        return new RouteCreatedResponse(route.getId());
    }

    /** A-R03 编辑路线基本信息（全量覆盖；status 缺省保持原值） */
    @Transactional(rollbackFor = Exception.class)
    public void updateRoute(Long id, SaveRouteRequest request, String ip) {
        LearningRoute existing = requireRoute(id);
        Subject subject = requireActiveSubject(request.getSubjectId());
        String name = request.getName().trim();
        LearningRoute update = new LearningRoute();
        update.setId(id);
        update.setName(name);
        update.setSubjectId(subject.getId());
        update.setStatus(request.getStatus() == null ? existing.getStatus() : request.getStatus());
        update.setIcon(resolveRequestIcon(request.getIcon(), subject));
        update.setTargetEducation(normalizeNullable(request.getTargetEducation()));
        update.setDescription(normalizeNullable(request.getDescription()));
        routeMapper.updateRouteFields(update);
        recordLog("修改", "学习路线", name, ip);
    }

    /** A-R04 启用 / 禁用路线 */
    @Transactional(rollbackFor = Exception.class)
    public void updateStatus(Long id, RouteStatusRequest request, String ip) {
        LearningRoute existing = requireRoute(id);
        int status = request.getStatus();
        routeMapper.updateStatus(id, status);
        recordLog(status == STATUS_ENABLED ? "启用" : "禁用", "学习路线", existing.getName(), ip);
    }

    /** A-R05 删除路线（逻辑删除 + 级联逻辑删除 route_course，完成记录保留） */
    @Transactional(rollbackFor = Exception.class)
    public void deleteRoute(Long id, String ip) {
        LearningRoute existing = requireRoute(id);
        routeMapper.deleteById(id);
        routeCourseMapper.deactivateByRouteId(id);
        recordLog("删除", "学习路线", existing.getName(), ip);
    }

    /** A-R06 路线详情 + 扁平有序课程列表 */
    public RouteDetailResponse getDetail(Long id) {
        LearningRoute route = requireRoute(id);
        Subject subject = subjectMapper.selectById(route.getSubjectId());
        List<RouteCourseViewRow> rows = routeCourseMapper.selectActiveCourseRowsByRouteId(id);
        long totalDuration = 0;
        List<RouteCourseItem> courses = new ArrayList<>(rows.size());
        List<RouteCoursePreviewItem> preview = new ArrayList<>();
        for (int i = 0; i < rows.size(); i++) {
            RouteCourseViewRow row = rows.get(i);
            totalDuration += row.getDurationMinutes() == null ? 0 : row.getDurationMinutes();
            RouteCourseItem item = new RouteCourseItem(row.getCourseId(), row.getName(), row.getBvid(),
                    row.getDurationMinutes(), row.getSortOrder());
            courses.add(item);
            if (i < PREVIEW_COURSE_LIMIT) {
                preview.add(new RouteCoursePreviewItem(row.getCourseId(), row.getName(), row.getBvid(),
                        row.getDurationMinutes()));
            }
        }
        return new RouteDetailResponse(
                route.getId(),
                route.getName(),
                resolveIcon(route, subject),
                route.getSubjectId(),
                subject == null ? null : subject.getName(),
                route.getTargetEducation(),
                route.getDescription(),
                route.getStatus(),
                statusLabel(route.getStatus()),
                rows.size(),
                totalDuration,
                preview,
                courses
        );
    }

    /** A-R07 从课程库批量添加课程（已添加幂等跳过，新课追加末尾） */
    @Transactional(rollbackFor = Exception.class)
    public AddRouteCoursesResponse addCourses(Long routeId, RouteCourseIdsRequest request, String ip) {
        LearningRoute route = requireRoute(routeId);
        List<Long> courseIds = normalizeCourseIds(request.getCourseIds());
        if (courseIds.isEmpty()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "请选择要添加的课程");
        }
        List<Course> found = courseMapper.selectBatchIds(courseIds);
        Set<Long> foundIds = new HashSet<>();
        for (Course course : found) {
            foundIds.add(course.getId());
        }
        for (Long courseId : courseIds) {
            if (!foundIds.contains(courseId)) {
                throw new BizException(ErrorCode.NOT_FOUND, "所选课程不存在或已删除");
            }
        }

        Map<Long, RouteCourse> existingByCourse = new HashMap<>();
        for (RouteCourse row : routeCourseMapper.selectAllByRouteIdIncludingDeleted(routeId)) {
            existingByCourse.put(row.getCourseId(), row);
        }
        int nextSortOrder = routeCourseMapper.selectMaxSortOrder(routeId) + 1;
        int addedCount = 0;
        int skippedCount = 0;
        for (Long courseId : courseIds) {
            RouteCourse existing = existingByCourse.get(courseId);
            if (existing != null && Integer.valueOf(0).equals(existing.getDeleteFlag())) {
                skippedCount++;
                continue;
            }
            if (existing != null) {
                routeCourseMapper.updateDeleteFlag(existing.getId(), 0);
                routeCourseMapper.updateSortOrderById(existing.getId(), nextSortOrder);
            } else {
                RouteCourse insert = new RouteCourse();
                insert.setRouteId(routeId);
                insert.setCourseId(courseId);
                insert.setSortOrder(nextSortOrder);
                routeCourseMapper.insert(insert);
            }
            nextSortOrder++;
            addedCount++;
        }
        recordLog("修改", "学习路线", route.getName() + "（添加课程：" + addedCount + " 门）", ip);
        return new AddRouteCoursesResponse(addedCount, skippedCount);
    }

    /** A-R08 从路线移除课程（行翻转 delete_flag，剩余课程不重排） */
    @Transactional(rollbackFor = Exception.class)
    public void removeCourse(Long routeId, Long courseId, String ip) {
        LearningRoute route = requireRoute(routeId);
        RouteCourse existing = routeCourseMapper.selectByRouteAndCourseIncludingDeleted(routeId, courseId);
        if (existing == null || !Integer.valueOf(0).equals(existing.getDeleteFlag())) {
            throw new BizException(ErrorCode.NOT_FOUND, "该课程不在本路线中");
        }
        routeCourseMapper.updateDeleteFlag(existing.getId(), 1);
        recordLog("修改", "学习路线", route.getName() + "（移除课程）", ip);
    }

    /** A-R09 学习顺序重排（传入当前课程全量有序数组，按 1 起重写 sort_order） */
    @Transactional(rollbackFor = Exception.class)
    public void sortCourses(Long routeId, RouteCourseIdsRequest request, String ip) {
        LearningRoute route = requireRoute(routeId);
        List<Long> rawIds = request.getCourseIds();
        if (rawIds == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "课程排序列表不能为空");
        }
        Set<Long> uniqueIds = new HashSet<>();
        for (Long id : rawIds) {
            if (id == null || id <= 0) {
                throw new BizException(ErrorCode.PARAM_INVALID, "课程ID不合法");
            }
            if (!uniqueIds.add(id)) {
                throw new BizException(ErrorCode.PARAM_INVALID, "课程排序列表存在重复课程");
            }
        }
        List<RouteCourseViewRow> activeRows = routeCourseMapper.selectActiveCourseRowsByRouteId(routeId);
        Set<Long> activeIds = new HashSet<>();
        for (RouteCourseViewRow row : activeRows) {
            activeIds.add(row.getCourseId());
        }
        if (activeIds.size() != rawIds.size() || !activeIds.containsAll(rawIds)) {
            throw new BizException(ErrorCode.PARAM_INVALID,
                    "课程列表与路线当前课程不一致，请刷新后重试");
        }
        for (int i = 0; i < rawIds.size(); i++) {
            routeCourseMapper.updateSortOrder(routeId, rawIds.get(i), i + 1);
        }
        recordLog("修改", "学习路线", route.getName() + "（课程排序）", ip);
    }

    /** A-R10 学科字典（仅未删除学科，按 sort_order、id 升序） */
    public List<RouteSubjectOption> listSubjectOptions() {
        return loadOrderedSubjects().stream()
                .map(subject -> new RouteSubjectOption(subject.getId(), subject.getName()))
                .toList();
    }

    /**
     * A-R11 候选课程（本学科宽口径分组 + 其他学科按主学科分组，标注已添加）。
     * routeId=0 且传 subjectId 时用于新建路线弹窗（路线尚未落库，不存在已添加课程）。
     */
    public RouteCourseCandidatesResponse courseCandidates(Long routeId, Long subjectId, String keyword) {
        Long targetSubjectId;
        Set<Long> addedCourseIds = new HashSet<>();
        if (routeId != null && routeId == 0L) {
            if (subjectId == null) {
                throw new BizException(ErrorCode.PARAM_INVALID, "请选择关联学科");
            }
            Subject subject = requireActiveSubject(subjectId);
            targetSubjectId = subject.getId();
        } else {
            LearningRoute route = requireRoute(routeId);
            targetSubjectId = route.getSubjectId();
            addedCourseIds.addAll(routeCourseMapper.selectActiveCourseIdsByRouteId(routeId));
        }
        List<Subject> subjects = loadOrderedSubjects();
        Map<Long, Subject> subjectMap = new LinkedHashMap<>();
        for (Subject subject : subjects) {
            subjectMap.put(subject.getId(), subject);
        }
        Subject routeSubject = subjectMap.get(targetSubjectId);

        String trimmedKeyword = keyword == null ? "" : keyword.trim();
        LambdaQueryWrapper<Course> wrapper = new LambdaQueryWrapper<>();
        if (!trimmedKeyword.isEmpty()) {
            wrapper.like(Course::getName, trimmedKeyword);
        }
        wrapper.last("ORDER BY (sort_order IS NULL) ASC, sort_order ASC, id DESC");
        List<Course> courses = courseMapper.selectList(wrapper);

        Set<Long> associatedSubjectCourseIds = new HashSet<>(
                courseSubjectMapper.selectActiveCourseIdsBySubjectId(targetSubjectId));
        List<Course> mainCourses = new ArrayList<>();
        Map<Long, List<Course>> otherBySubject = new LinkedHashMap<>();
        for (Course course : courses) {
            boolean belongsMain = targetSubjectId.equals(course.getSubjectId())
                    || associatedSubjectCourseIds.contains(course.getId());
            if (belongsMain) {
                mainCourses.add(course);
                continue;
            }
            Long groupKey = course.getSubjectId();
            if (groupKey != null && !subjectMap.containsKey(groupKey)) {
                groupKey = null;
            }
            otherBySubject.computeIfAbsent(groupKey, key -> new ArrayList<>()).add(course);
        }

        List<RouteCandidateGroup> groups = new ArrayList<>();
        if (!mainCourses.isEmpty()) {
            groups.add(new RouteCandidateGroup(targetSubjectId,
                    routeSubject == null ? "本学科" : routeSubject.getName(), true,
                    toCandidateCourses(mainCourses, addedCourseIds)));
        }
        for (Subject subject : subjects) {
            if (subject.getId().equals(targetSubjectId)) {
                continue;
            }
            List<Course> groupCourses = otherBySubject.get(subject.getId());
            if (groupCourses != null && !groupCourses.isEmpty()) {
                groups.add(new RouteCandidateGroup(subject.getId(), subject.getName(), false,
                        toCandidateCourses(groupCourses, addedCourseIds)));
            }
        }
        List<Course> fallbackCourses = otherBySubject.get(null);
        if (fallbackCourses != null && !fallbackCourses.isEmpty()) {
            groups.add(new RouteCandidateGroup(null, OTHER_SUBJECT_NAME, false,
                    toCandidateCourses(fallbackCourses, addedCourseIds)));
        }
        return new RouteCourseCandidatesResponse(routeId, groups);
    }

    // ============================
    // 内部辅助
    // ============================

    private List<RouteCandidateCourse> toCandidateCourses(List<Course> courses, Set<Long> addedCourseIds) {
        List<RouteCandidateCourse> result = new ArrayList<>(courses.size());
        for (Course course : courses) {
            result.add(new RouteCandidateCourse(course.getId(), course.getName(), course.getBvid(),
                    course.getDurationMinutes(), addedCourseIds.contains(course.getId())));
        }
        return result;
    }

    private List<Long> normalizeCourseIds(List<Long> rawIds) {
        if (rawIds == null) {
            return List.of();
        }
        Set<Long> result = new LinkedHashSet<>();
        for (Long id : rawIds) {
            if (id == null || id <= 0) {
                throw new BizException(ErrorCode.PARAM_INVALID, "课程ID不合法");
            }
            result.add(id);
        }
        return new ArrayList<>(result);
    }

    private LearningRoute requireRoute(Long id) {
        LearningRoute route = routeMapper.selectById(id);
        if (route == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "学习路线不存在");
        }
        return route;
    }

    private Subject requireActiveSubject(Long subjectId) {
        if (subjectId == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "请选择关联学科");
        }
        Subject subject = subjectMapper.selectById(subjectId);
        if (subject == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "所选学科不存在");
        }
        return subject;
    }

    private List<Subject> loadOrderedSubjects() {
        return subjectMapper.selectList(new LambdaQueryWrapper<Subject>()
                .orderByAsc(Subject::getSortOrder)
                .orderByAsc(Subject::getId));
    }

    private Map<Long, Subject> loadSubjectMap() {
        Map<Long, Subject> map = new LinkedHashMap<>();
        for (Subject subject : loadOrderedSubjects()) {
            map.put(subject.getId(), subject);
        }
        return map;
    }

    private String resolveRequestIcon(String icon, Subject subject) {
        String normalized = normalizeNullable(icon);
        if (normalized != null) {
            return normalized;
        }
        if (subject.getIcon() != null && !subject.getIcon().isBlank()) {
            return subject.getIcon().trim();
        }
        return FALLBACK_ICON;
    }

    private String resolveIcon(LearningRoute route, Subject subject) {
        if (route.getIcon() != null && !route.getIcon().isBlank()) {
            return route.getIcon();
        }
        if (subject != null && subject.getIcon() != null && !subject.getIcon().isBlank()) {
            return subject.getIcon();
        }
        return FALLBACK_ICON;
    }

    private String statusLabel(Integer status) {
        return Integer.valueOf(STATUS_ENABLED).equals(status) ? "已启用" : "已禁用";
    }

    private String normalizeNullable(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private void recordLog(String action, String targetType, String targetName, String ip) {
        LoginUser currentUser = SecurityUtils.getCurrentUser();
        operationLogService.record(currentUser.userId(), currentUser.account(), action,
                targetType, targetName, ip);
    }
}
