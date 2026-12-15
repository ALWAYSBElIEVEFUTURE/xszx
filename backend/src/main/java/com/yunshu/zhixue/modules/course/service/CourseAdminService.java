package com.yunshu.zhixue.modules.course.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.yunshu.zhixue.common.exception.BizException;
import com.yunshu.zhixue.common.exception.ErrorCode;
import com.yunshu.zhixue.common.response.PageResult;
import com.yunshu.zhixue.modules.course.dto.CourseListItem;
import com.yunshu.zhixue.modules.course.dto.CourseStatsResponse;
import com.yunshu.zhixue.modules.course.dto.SaveCourseRequest;
import com.yunshu.zhixue.modules.course.dto.SubjectOption;
import com.yunshu.zhixue.modules.course.entity.Course;
import com.yunshu.zhixue.modules.course.entity.CourseSubject;
import com.yunshu.zhixue.modules.course.mapper.CourseMapper;
import com.yunshu.zhixue.modules.course.mapper.CourseSubjectMapper;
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
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * B站课程库业务（A-C01 ~ A-C05）：统计、列表、新增、编辑、删除。
 */
@Service
public class CourseAdminService {

    private final CourseMapper courseMapper;
    private final CourseSubjectMapper courseSubjectMapper;
    private final SubjectMapper subjectMapper;
    private final OperationLogService operationLogService;

    public CourseAdminService(CourseMapper courseMapper,
                              CourseSubjectMapper courseSubjectMapper,
                              SubjectMapper subjectMapper,
                              OperationLogService operationLogService) {
        this.courseMapper = courseMapper;
        this.courseSubjectMapper = courseSubjectMapper;
        this.subjectMapper = subjectMapper;
        this.operationLogService = operationLogService;
    }

    /** A-C01 统计卡 3 项 + 学科字典 */
    public CourseStatsResponse stats() {
        long totalCourses = courseMapper.countActiveCourses();
        long totalMinutes = courseMapper.sumActiveDurationMinutes();
        long totalHours = totalMinutes / 60;
        long subjectCount = courseMapper.countRelatedSubjects();
        return new CourseStatsResponse(totalCourses, totalHours, subjectCount, listSubjectOptions());
    }

    /** 学科字典（按 sort_order、id 升序，仅未删除学科） */
    public List<SubjectOption> listSubjectOptions() {
        return loadActiveSubjects().values().stream()
                .map(subject -> new SubjectOption(subject.getId(), subject.getName()))
                .toList();
    }

    /** A-C02 课程列表（分页 + 关键词/学科/来源筛选） */
    public PageResult<CourseListItem> list(String keyword, Long subjectId, Integer source,
                                           int page, int pageSize) {
        if (page < 1 || pageSize < 1 || pageSize > 100) {
            throw new BizException(ErrorCode.PARAM_INVALID, "分页参数不合法");
        }
        if (source != null && source != 1 && source != 2) {
            throw new BizException(ErrorCode.PARAM_INVALID, "来源筛选不合法");
        }
        if (subjectId != null && subjectId < 0) {
            throw new BizException(ErrorCode.PARAM_INVALID, "学科筛选不合法");
        }

        LambdaQueryWrapper<Course> wrapper = new LambdaQueryWrapper<>();
        String trimmedKeyword = keyword == null ? "" : keyword.trim();
        if (!trimmedKeyword.isEmpty()) {
            wrapper.like(Course::getName, trimmedKeyword);
        }
        if (source != null) {
            wrapper.eq(Course::getSource, source);
        }
        if (subjectId != null) {
            if (subjectId == 0L) {
                wrapper.isNull(Course::getSubjectId);
            } else {
                wrapper.apply("(subject_id = {0} OR EXISTS (SELECT 1 FROM course_subject cs " +
                        "WHERE cs.course_id = course.id AND cs.subject_id = {0} AND cs.delete_flag = 0))",
                        subjectId);
            }
        }
        // 导入批次在前（sort_order 升序，Excel 行序），非导入批次在后（最新在前）
        wrapper.last("ORDER BY (sort_order IS NULL) ASC, sort_order ASC, id DESC");

        Page<Course> pageResult = courseMapper.selectPage(new Page<>(page, pageSize), wrapper);
        List<Course> records = pageResult.getRecords();
        List<CourseListItem> items = buildListItems(records);
        return PageResult.of(items, pageResult.getTotal(), page, pageSize);
    }

    /** A-C03 新增课程 */
    @Transactional(rollbackFor = Exception.class)
    public void create(SaveCourseRequest request, String ip) {
        String name = request.getName().trim();
        String bvid = normalizeNullable(request.getBvid());
        String coverUrl = normalizeNullable(request.getCoverUrl());
        String link = normalizeNullable(request.getLink());
        int source = request.getSource() == null ? 1 : request.getSource();
        Long subjectId = request.getSubjectId();
        if (subjectId != null) {
            requireActiveSubject(subjectId, "所选学科不存在");
        }
        List<Long> extras = normalizeExtraSubjectIds(subjectId, request.getSubjectIds());
        if (extras == null) {
            extras = List.of();
        }
        if (bvid != null && courseMapper.countByBvidIncludingDeleted(bvid, null) > 0) {
            throw new BizException(ErrorCode.NAME_DUPLICATED, "BV号已存在");
        }

        Course course = new Course();
        course.setName(name);
        course.setBvid(bvid);
        course.setCoverUrl(coverUrl);
        course.setDurationMinutes(request.getDurationMinutes());
        course.setSource(source);
        course.setLink(link);
        course.setSubjectId(subjectId);
        courseMapper.insert(course);
        replaceCourseSubjects(course.getId(), extras);
        recordLog("新增", "课程", name, ip);
    }

    /** A-C04 编辑课程 */
    @Transactional(rollbackFor = Exception.class)
    public void update(Long id, SaveCourseRequest request, String ip) {
        Course existing = courseMapper.selectById(id);
        if (existing == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "课程不存在");
        }
        String name = request.getName().trim();
        String bvid = normalizeNullable(request.getBvid());
        String coverUrl = normalizeNullable(request.getCoverUrl());
        String link = normalizeNullable(request.getLink());
        int source = request.getSource() == null ? 1 : request.getSource();
        Long subjectId = request.getSubjectId();
        if (subjectId != null) {
            requireActiveSubject(subjectId, "所选学科不存在");
        }
        // subjectIds 缺省/null = 不修改关联学科；[] = 清空；非空 = 整体替换
        List<Long> extras = normalizeExtraSubjectIds(subjectId, request.getSubjectIds());
        if (bvid != null && courseMapper.countByBvidIncludingDeleted(bvid, id) > 0) {
            throw new BizException(ErrorCode.NAME_DUPLICATED, "BV号已存在");
        }

        Course course = new Course();
        course.setId(id);
        course.setName(name);
        course.setBvid(bvid);
        course.setCoverUrl(coverUrl);
        course.setDurationMinutes(request.getDurationMinutes());
        course.setSource(source);
        course.setLink(link);
        course.setSubjectId(subjectId);
        // 显式更新可空列（空值即清空），不改变导入排序号
        courseMapper.updateCourseFields(course);
        if (extras != null) {
            replaceCourseSubjects(id, extras);
        }
        recordLog("修改", "课程", name, ip);
    }

    /** A-C05 删除课程（被学习路线引用时 30007 阻止） */
    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id, String ip) {
        Course existing = courseMapper.selectById(id);
        if (existing == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "课程不存在");
        }
        List<Long> routeIds = courseMapper.selectReferencedRouteIds(List.of(id));
        if (!routeIds.isEmpty()) {
            throw new BizException(ErrorCode.ASSOCIATED_CONTENT_EXISTS,
                    "该课程已被 " + routeIds.size() + " 条学习路线引用，无法删除");
        }
        courseMapper.deleteById(id);
        courseSubjectMapper.deactivateByCourseId(id);
        recordLog("删除", "课程", existing.getName(), ip);
    }

    /**
     * 整体替换课程的额外关联学科（按行翻转 delete_flag，规避 uk_course_subject 不含 delete_flag 的冲突）。
     */
    public void replaceCourseSubjects(Long courseId, List<Long> targetSubjectIds) {
        Set<Long> target = new LinkedHashSet<>();
        if (targetSubjectIds != null) {
            for (Long subjectId : targetSubjectIds) {
                if (subjectId != null) {
                    target.add(subjectId);
                }
            }
        }
        List<CourseSubject> existing = courseSubjectMapper.selectAllByCourseIdIncludingDeleted(courseId);
        Map<Long, CourseSubject> rowBySubject = new HashMap<>();
        for (CourseSubject row : existing) {
            rowBySubject.put(row.getSubjectId(), row);
        }
        for (Long subjectId : target) {
            CourseSubject row = rowBySubject.get(subjectId);
            if (row == null) {
                CourseSubject insert = new CourseSubject();
                insert.setCourseId(courseId);
                insert.setSubjectId(subjectId);
                courseSubjectMapper.insert(insert);
            } else if (!Integer.valueOf(0).equals(row.getDeleteFlag())) {
                courseSubjectMapper.updateDeleteFlag(row.getId(), 0);
            }
        }
        for (CourseSubject row : existing) {
            if (!target.contains(row.getSubjectId()) && Integer.valueOf(0).equals(row.getDeleteFlag())) {
                courseSubjectMapper.updateDeleteFlag(row.getId(), 1);
            }
        }
    }

    /** 校验学科存在（未删除） */
    public void requireActiveSubject(Long subjectId, String message) {
        Subject subject = subjectMapper.selectById(subjectId);
        if (subject == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, message);
        }
    }

    public String normalizeNullable(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    /**
     * 校验并规范化额外关联学科：
     * - raw 为 null 返回 null（调用方据此区分「不修改」）；
     * - 去重、去除主学科自身；选择「其他学科」（subjectId 为空）时不可同时关联其他学科。
     */
    private List<Long> normalizeExtraSubjectIds(Long subjectId, List<Long> raw) {
        if (raw == null) {
            return null;
        }
        if (raw.size() > 50) {
            throw new BizException(ErrorCode.PARAM_INVALID, "关联学科数量过多");
        }
        Set<Long> extras = new LinkedHashSet<>();
        for (Long subjectIdItem : raw) {
            if (subjectIdItem == null || subjectIdItem <= 0) {
                throw new BizException(ErrorCode.PARAM_INVALID, "关联学科参数不合法");
            }
            if (subjectIdItem.equals(subjectId)) {
                continue;
            }
            requireActiveSubject(subjectIdItem, "所选关联学科不存在");
            extras.add(subjectIdItem);
        }
        if (subjectId == null && !extras.isEmpty()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "选择「其他学科」时不可同时关联其他学科");
        }
        return new ArrayList<>(extras);
    }

    private List<CourseListItem> buildListItems(List<Course> courses) {
        if (courses.isEmpty()) {
            return List.of();
        }
        Map<Long, Subject> subjectMap = loadActiveSubjects();
        List<Long> courseIds = courses.stream().map(Course::getId).toList();
        List<CourseSubject> relations = courseSubjectMapper.selectList(
                new LambdaQueryWrapper<CourseSubject>()
                        .in(CourseSubject::getCourseId, courseIds)
                        .orderByAsc(CourseSubject::getId));
        Map<Long, List<Long>> extrasByCourse = new HashMap<>();
        for (CourseSubject relation : relations) {
            extrasByCourse.computeIfAbsent(relation.getCourseId(), key -> new ArrayList<>())
                    .add(relation.getSubjectId());
        }

        List<CourseListItem> items = new ArrayList<>(courses.size());
        for (Course course : courses) {
            List<SubjectOption> subjectTags = new ArrayList<>();
            List<Long> subjectIds = new ArrayList<>();
            Set<Long> seen = new HashSet<>();
            Long primaryId = course.getSubjectId();
            if (primaryId != null && seen.add(primaryId)) {
                Subject primary = subjectMap.get(primaryId);
                if (primary != null) {
                    subjectTags.add(new SubjectOption(primary.getId(), primary.getName()));
                    subjectIds.add(primaryId);
                }
            }
            for (Long extraId : extrasByCourse.getOrDefault(course.getId(), List.of())) {
                if (extraId != null && seen.add(extraId)) {
                    Subject extra = subjectMap.get(extraId);
                    if (extra != null) {
                        subjectTags.add(new SubjectOption(extra.getId(), extra.getName()));
                        subjectIds.add(extraId);
                    }
                }
            }
            items.add(new CourseListItem(course.getId(), course.getName(), course.getBvid(),
                    course.getCoverUrl(), course.getDurationMinutes(), course.getSource(),
                    course.getLink(), course.getSubjectId(), subjectIds, subjectTags,
                    course.getSortOrder(), course.getCreatedAt()));
        }
        return items;
    }

    /** 未删除学科（按 sort_order、id 升序），LinkedHashMap 保持排序 */
    public Map<Long, Subject> loadActiveSubjects() {
        List<Subject> subjects = subjectMapper.selectList(new LambdaQueryWrapper<Subject>()
                .orderByAsc(Subject::getSortOrder)
                .orderByAsc(Subject::getId));
        Map<Long, Subject> map = new java.util.LinkedHashMap<>();
        for (Subject subject : subjects) {
            map.put(subject.getId(), subject);
        }
        return map;
    }

    private void recordLog(String action, String targetType, String targetName, String ip) {
        LoginUser currentUser = SecurityUtils.getCurrentUser();
        operationLogService.record(currentUser.userId(), currentUser.account(), action,
                targetType, targetName, ip);
    }
}
