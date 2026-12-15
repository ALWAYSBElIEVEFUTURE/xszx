package com.yunshu.zhixue.modules.subject.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.yunshu.zhixue.common.exception.BizException;
import com.yunshu.zhixue.common.exception.ErrorCode;
import com.yunshu.zhixue.modules.subject.dto.IdCountRow;
import com.yunshu.zhixue.modules.subject.dto.SaveStageRequest;
import com.yunshu.zhixue.modules.subject.dto.SaveSubjectRequest;
import com.yunshu.zhixue.modules.subject.dto.SortRequest;
import com.yunshu.zhixue.modules.subject.dto.StageItem;
import com.yunshu.zhixue.modules.subject.dto.StageStatusRequest;
import com.yunshu.zhixue.modules.subject.dto.SubjectCardItem;
import com.yunshu.zhixue.modules.subject.dto.SubjectStatsResponse;
import com.yunshu.zhixue.modules.subject.entity.Stage;
import com.yunshu.zhixue.modules.subject.entity.Subject;
import com.yunshu.zhixue.modules.subject.mapper.StageMapper;
import com.yunshu.zhixue.modules.subject.mapper.SubjectMapper;
import com.yunshu.zhixue.modules.subject.mapper.SubjectStatsMapper;
import com.yunshu.zhixue.modules.system.service.OperationLogService;
import com.yunshu.zhixue.security.LoginUser;
import com.yunshu.zhixue.security.SecurityUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 学科管理业务（A-S01 ~ A-S11；阶段随学科权限点）。
 */
@Service
public class SubjectAdminService {

    private static final String DEFAULT_STAGE_ICON = "📁";
    private static final int STAGE_STATUS_ENABLED = 1;

    private final SubjectMapper subjectMapper;
    private final StageMapper stageMapper;
    private final SubjectStatsMapper subjectStatsMapper;
    private final OperationLogService operationLogService;

    public SubjectAdminService(SubjectMapper subjectMapper,
                               StageMapper stageMapper,
                               SubjectStatsMapper subjectStatsMapper,
                               OperationLogService operationLogService) {
        this.subjectMapper = subjectMapper;
        this.stageMapper = stageMapper;
        this.subjectStatsMapper = subjectStatsMapper;
        this.operationLogService = operationLogService;
    }

    /** A-S01 统计卡 4 项 */
    public SubjectStatsResponse stats() {
        List<Subject> subjects = subjectMapper.selectList(null);
        List<Stage> stages = stageMapper.selectList(null);

        Set<Long> subjectIds = new HashSet<>();
        for (Subject subject : subjects) {
            subjectIds.add(subject.getId());
        }
        Set<Long> subjectsWithStageIds = new HashSet<>();
        long totalStages = 0;
        for (Stage stage : stages) {
            if (subjectIds.contains(stage.getSubjectId())) {
                totalStages++;
                subjectsWithStageIds.add(stage.getSubjectId());
            }
        }
        long totalQuestions = subjectStatsMapper.countAllQuestions();
        return new SubjectStatsResponse(subjects.size(), subjectsWithStageIds.size(),
                totalStages, totalQuestions);
    }

    /** A-S02 学科卡片列表 */
    public List<SubjectCardItem> listSubjects() {
        List<Subject> subjects = subjectMapper.selectList(new LambdaQueryWrapper<Subject>()
                .orderByAsc(Subject::getSortOrder)
                .orderByAsc(Subject::getId));
        List<Stage> stages = stageMapper.selectList(new LambdaQueryWrapper<Stage>()
                .orderByAsc(Stage::getSortOrder)
                .orderByAsc(Stage::getId));

        Map<Long, Long> questionCountByStage = toCountMap(subjectStatsMapper.countQuestionsByStage());
        Map<Long, Long> courseCountBySubject = toCountMap(subjectStatsMapper.countCoursesBySubject());
        Map<Long, Long> routeCountBySubject = toCountMap(subjectStatsMapper.countRoutesBySubject());

        Map<Long, List<StageItem>> stagesBySubject = new HashMap<>();
        for (Stage stage : stages) {
            long questionCount = questionCountByStage.getOrDefault(stage.getId(), 0L);
            StageItem item = new StageItem(stage.getId(), stage.getName(), stage.getIcon(),
                    stage.getSortOrder(), stage.getStatus(), questionCount);
            stagesBySubject.computeIfAbsent(stage.getSubjectId(), key -> new ArrayList<>()).add(item);
        }

        List<SubjectCardItem> result = new ArrayList<>();
        for (Subject subject : subjects) {
            List<StageItem> stageItems = stagesBySubject.getOrDefault(subject.getId(), List.of());
            long questionCount = 0;
            for (StageItem stageItem : stageItems) {
                questionCount += stageItem.questionCount();
            }
            result.add(new SubjectCardItem(
                    subject.getId(),
                    subject.getName(),
                    subject.getIcon(),
                    subject.getDescription(),
                    subject.getThemeColor(),
                    subject.getSortOrder(),
                    courseCountBySubject.getOrDefault(subject.getId(), 0L),
                    routeCountBySubject.getOrDefault(subject.getId(), 0L),
                    questionCount,
                    stageItems
            ));
        }
        return result;
    }

    /** A-S03 新增学科 */
    @Transactional(rollbackFor = Exception.class)
    public void createSubject(SaveSubjectRequest request, String ip) {
        String name = request.getName().trim();
        if (subjectMapper.countByNameIncludingDeleted(name) > 0) {
            throw new BizException(ErrorCode.NAME_DUPLICATED, "学科名称已存在");
        }
        Subject subject = new Subject();
        subject.setName(name);
        subject.setIcon(request.getIcon().trim());
        subject.setDescription(request.getDescription().trim());
        subject.setThemeColor(request.getThemeColor().trim());
        subject.setSortOrder(request.getSortOrder());
        subjectMapper.insert(subject);
        recordLog("新增", "学科", name, ip);
    }

    /** A-S04 编辑学科 */
    @Transactional(rollbackFor = Exception.class)
    public void updateSubject(Long id, SaveSubjectRequest request, String ip) {
        Subject existing = requireSubject(id);
        String name = request.getName().trim();
        if (subjectMapper.countByNameIncludingDeletedExcludingId(name, id) > 0) {
            throw new BizException(ErrorCode.NAME_DUPLICATED, "学科名称已存在");
        }
        Subject update = new Subject();
        update.setId(existing.getId());
        update.setName(name);
        update.setIcon(request.getIcon().trim());
        update.setDescription(request.getDescription().trim());
        update.setThemeColor(request.getThemeColor().trim());
        update.setSortOrder(request.getSortOrder());
        subjectMapper.updateById(update);
        recordLog("修改", "学科", name, ip);
    }

    /** A-S05 学科上移 / 下移（首末位空操作） */
    @Transactional(rollbackFor = Exception.class)
    public void sortSubject(SortRequest request, String ip) {
        List<Subject> subjects = subjectMapper.selectList(new LambdaQueryWrapper<Subject>()
                .orderByAsc(Subject::getSortOrder)
                .orderByAsc(Subject::getId));
        int currentIndex = -1;
        for (int i = 0; i < subjects.size(); i++) {
            if (subjects.get(i).getId().equals(request.getId())) {
                currentIndex = i;
                break;
            }
        }
        if (currentIndex == -1) {
            throw new BizException(ErrorCode.NOT_FOUND, "学科不存在");
        }
        int direction = "up".equals(request.getMove()) ? -1 : 1;
        int targetIndex = currentIndex + direction;
        if (targetIndex < 0 || targetIndex >= subjects.size()) {
            return;
        }
        Subject moving = subjects.get(currentIndex);
        subjects.set(currentIndex, subjects.get(targetIndex));
        subjects.set(targetIndex, moving);
        // 重新按当前顺序赋连续排序号，避免排序号重复或空洞导致移动失效
        for (int i = 0; i < subjects.size(); i++) {
            Subject ordered = subjects.get(i);
            if (!Integer.valueOf(i + 1).equals(ordered.getSortOrder())) {
                Subject update = new Subject();
                update.setId(ordered.getId());
                update.setSortOrder(i + 1);
                subjectMapper.updateById(update);
            }
        }
        recordLog("修改", "学科", moving.getName() + "（排序）", ip);
    }

    /** A-S06 删除学科（存在阶段/题目/课程/路线关联时 30007 阻止） */
    @Transactional(rollbackFor = Exception.class)
    public void deleteSubject(Long id, String ip) {
        Subject existing = requireSubject(id);
        long stageCount = stageMapper.selectCount(new LambdaQueryWrapper<Stage>()
                .eq(Stage::getSubjectId, id));
        long questionCount = subjectStatsMapper.countQuestionsBySubjectId(id);
        long courseCount = subjectStatsMapper.countCoursesBySubjectId(id);
        long routeCount = subjectStatsMapper.countRoutesBySubjectId(id);
        if (stageCount > 0 || questionCount > 0 || courseCount > 0 || routeCount > 0) {
            List<String> relations = new ArrayList<>();
            if (stageCount > 0) {
                relations.add("阶段 " + stageCount + " 个");
            }
            if (questionCount > 0) {
                relations.add("题目 " + questionCount + " 道");
            }
            if (courseCount > 0) {
                relations.add("课程 " + courseCount + " 门");
            }
            if (routeCount > 0) {
                relations.add("学习路线 " + routeCount + " 条");
            }
            throw new BizException(ErrorCode.ASSOCIATED_CONTENT_EXISTS,
                    "该学科存在关联内容（" + String.join("、", relations) + "），请先处理关联内容后再删除");
        }
        subjectMapper.deleteById(id);
        recordLog("删除", "学科", existing.getName(), ip);
    }

    /** A-S07 新增阶段 */
    @Transactional(rollbackFor = Exception.class)
    public void createStage(Long subjectId, SaveStageRequest request, String ip) {
        Subject subject = requireSubject(subjectId);
        String name = request.getName().trim();
        if (stageMapper.countBySubjectAndNameIncludingDeleted(subjectId, name) > 0) {
            throw new BizException(ErrorCode.NAME_DUPLICATED, "该学科下阶段名称已存在");
        }
        Stage stage = new Stage();
        stage.setSubjectId(subjectId);
        stage.setName(name);
        String stageIcon = normalizeStageIcon(request.getIcon());
        assertStageIconDistinct(subject, stageIcon);
        stage.setIcon(stageIcon);
        stage.setSortOrder(request.getSortOrder() == null
                ? nextStageSortOrder(subjectId)
                : request.getSortOrder());
        stage.setStatus(STAGE_STATUS_ENABLED);
        stageMapper.insert(stage);
        recordLog("新增", "阶段", subject.getName() + " / " + name, ip);
    }

    /** A-S08 编辑阶段 */
    @Transactional(rollbackFor = Exception.class)
    public void updateStage(Long subjectId, Long id, SaveStageRequest request, String ip) {
        Subject subject = requireSubject(subjectId);
        Stage existing = requireStage(subjectId, id);
        String name = request.getName().trim();
        if (stageMapper.countBySubjectAndNameIncludingDeletedExcludingId(subjectId, name, id) > 0) {
            throw new BizException(ErrorCode.NAME_DUPLICATED, "该学科下阶段名称已存在");
        }
        String stageIcon = normalizeStageIcon(request.getIcon());
        assertStageIconDistinct(subject, stageIcon);
        Stage update = new Stage();
        update.setId(existing.getId());
        update.setName(name);
        update.setIcon(stageIcon);
        if (request.getSortOrder() != null) {
            update.setSortOrder(request.getSortOrder());
        }
        stageMapper.updateById(update);
        recordLog("修改", "阶段", subject.getName() + " / " + name, ip);
    }

    /** A-S09 阶段上移 / 下移（首末位空操作） */
    @Transactional(rollbackFor = Exception.class)
    public void sortStage(Long subjectId, SortRequest request, String ip) {
        Subject subject = requireSubject(subjectId);
        List<Stage> stages = stageMapper.selectList(new LambdaQueryWrapper<Stage>()
                .eq(Stage::getSubjectId, subjectId)
                .orderByAsc(Stage::getSortOrder)
                .orderByAsc(Stage::getId));
        int currentIndex = -1;
        for (int i = 0; i < stages.size(); i++) {
            if (stages.get(i).getId().equals(request.getId())) {
                currentIndex = i;
                break;
            }
        }
        if (currentIndex == -1) {
            throw new BizException(ErrorCode.NOT_FOUND, "阶段不存在");
        }
        int direction = "up".equals(request.getMove()) ? -1 : 1;
        int targetIndex = currentIndex + direction;
        if (targetIndex < 0 || targetIndex >= stages.size()) {
            return;
        }
        Stage moving = stages.get(currentIndex);
        stages.set(currentIndex, stages.get(targetIndex));
        stages.set(targetIndex, moving);
        for (int i = 0; i < stages.size(); i++) {
            Stage ordered = stages.get(i);
            if (!Integer.valueOf(i + 1).equals(ordered.getSortOrder())) {
                Stage update = new Stage();
                update.setId(ordered.getId());
                update.setSortOrder(i + 1);
                stageMapper.updateById(update);
            }
        }
        recordLog("修改", "阶段", subject.getName() + " / " + moving.getName() + "（排序）", ip);
    }

    /** A-S10 阶段启用 / 停用 */
    @Transactional(rollbackFor = Exception.class)
    public void updateStageStatus(Long subjectId, Long id, StageStatusRequest request, String ip) {
        Subject subject = requireSubject(subjectId);
        Stage existing = requireStage(subjectId, id);
        Stage update = new Stage();
        update.setId(existing.getId());
        update.setStatus(request.getStatus());
        stageMapper.updateById(update);
        recordLog(request.getStatus() == STAGE_STATUS_ENABLED ? "启用" : "禁用", "阶段",
                subject.getName() + " / " + existing.getName(), ip);
    }

    /** A-S11 删除阶段（下有题目时 30007 阻止） */
    @Transactional(rollbackFor = Exception.class)
    public void deleteStage(Long subjectId, Long id, String ip) {
        Subject subject = requireSubject(subjectId);
        Stage existing = requireStage(subjectId, id);
        long questionCount = subjectStatsMapper.countQuestionsByStageId(id);
        if (questionCount > 0) {
            throw new BizException(ErrorCode.ASSOCIATED_CONTENT_EXISTS,
                    "该阶段下有 " + questionCount + " 道关联题目，请先处理相关题目后再删除");
        }
        stageMapper.deleteById(id);
        recordLog("删除", "阶段", subject.getName() + " / " + existing.getName(), ip);
    }

    private Subject requireSubject(Long id) {
        Subject subject = subjectMapper.selectById(id);
        if (subject == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "学科不存在");
        }
        return subject;
    }

    private Stage requireStage(Long subjectId, Long id) {
        Stage stage = stageMapper.selectById(id);
        if (stage == null || !subjectId.equals(stage.getSubjectId())) {
            throw new BizException(ErrorCode.NOT_FOUND, "阶段不存在");
        }
        return stage;
    }

    private int nextStageSortOrder(Long subjectId) {
        List<Stage> stages = stageMapper.selectList(new LambdaQueryWrapper<Stage>()
                .eq(Stage::getSubjectId, subjectId));
        int max = 0;
        for (Stage stage : stages) {
            if (stage.getSortOrder() != null && stage.getSortOrder() > max) {
                max = stage.getSortOrder();
            }
        }
        return Math.min(max + 1, 999);
    }

    private String normalizeStageIcon(String icon) {
        if (icon == null || icon.trim().isEmpty()) {
            return DEFAULT_STAGE_ICON;
        }
        return icon.trim();
    }

    /** 阶段图标不能与所属学科图标相同 */
    private void assertStageIconDistinct(Subject subject, String stageIcon) {
        String subjectIcon = subject.getIcon() == null ? "" : subject.getIcon().trim();
        if (!subjectIcon.isEmpty() && subjectIcon.equals(stageIcon)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "阶段图标不能与所属学科图标相同");
        }
    }

    private Map<Long, Long> toCountMap(List<IdCountRow> rows) {
        Map<Long, Long> map = new HashMap<>();
        for (IdCountRow row : rows) {
            if (row.getId() != null) {
                map.put(row.getId(), row.getTotal() == null ? 0L : row.getTotal());
            }
        }
        return map;
    }

    private void recordLog(String action, String targetType, String targetName, String ip) {
        LoginUser currentUser = SecurityUtils.getCurrentUser();
        operationLogService.record(currentUser.userId(), currentUser.account(), action,
                targetType, targetName, ip);
    }
}
