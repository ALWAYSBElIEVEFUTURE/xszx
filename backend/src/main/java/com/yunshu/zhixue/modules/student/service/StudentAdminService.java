package com.yunshu.zhixue.modules.student.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.yunshu.zhixue.common.exception.BizException;
import com.yunshu.zhixue.common.exception.ErrorCode;
import com.yunshu.zhixue.common.response.PageResult;
import com.yunshu.zhixue.modules.student.dto.StudentBatchIdsRequest;
import com.yunshu.zhixue.modules.student.dto.StudentBatchStatusRequest;
import com.yunshu.zhixue.modules.student.dto.StudentCountRow;
import com.yunshu.zhixue.modules.student.dto.StudentDetailResponse;
import com.yunshu.zhixue.modules.student.dto.StudentDetailStudyRow;
import com.yunshu.zhixue.modules.student.dto.StudentExportFile;
import com.yunshu.zhixue.modules.student.dto.StudentInterviewItem;
import com.yunshu.zhixue.modules.student.dto.StudentInterviewRow;
import com.yunshu.zhixue.modules.student.dto.StudentListItem;
import com.yunshu.zhixue.modules.student.dto.StudentStatusRequest;
import com.yunshu.zhixue.modules.student.dto.StudentStudyAggRow;
import com.yunshu.zhixue.modules.student.entity.Student;
import com.yunshu.zhixue.modules.student.mapper.StudentMapper;
import com.yunshu.zhixue.modules.system.service.OperationLogService;
import com.yunshu.zhixue.security.LoginUser;
import com.yunshu.zhixue.security.SecurityUtils;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 学员管理业务（A-U01 ~ A-U08）。
 */
@Service
public class StudentAdminService {

    private static final int STATUS_ENABLED = 1;
    private static final int MAX_BATCH_SIZE = 100;
    private static final int EXPORT_CHUNK_SIZE = 500;
    private static final ZoneId SHANGHAI = ZoneId.of("Asia/Shanghai");
    private static final DateTimeFormatter DISPLAY_TIME_FORMATTER =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final DateTimeFormatter FILE_TIME_FORMATTER =
            DateTimeFormatter.ofPattern("yyyyMMddHHmmss");
    private static final String[] EXPORT_HEADERS = {
            "学员昵称", "手机号", "邮箱", "注册时间", "最后登录",
            "学习天数", "刷题总数", "正确率", "面试次数", "状态"
    };

    private final StudentMapper studentMapper;
    private final OperationLogService operationLogService;

    public StudentAdminService(StudentMapper studentMapper,
                               OperationLogService operationLogService) {
        this.studentMapper = studentMapper;
        this.operationLogService = operationLogService;
    }

    /** A-U01 学员列表（关键词 + 状态筛选，分页，聚合当前页学习统计） */
    public PageResult<StudentListItem> list(String keyword, Integer status, int page, int pageSize) {
        validatePage(page, pageSize);
        LambdaQueryWrapper<Student> wrapper = buildFilterWrapper(keyword, status);
        wrapper.orderByDesc(Student::getCreatedAt).orderByDesc(Student::getId);
        Page<Student> pageResult = studentMapper.selectPage(new Page<>(page, pageSize), wrapper);
        List<Student> records = pageResult.getRecords();

        Map<Long, StudentStudyAggRow> studyMap = new HashMap<>();
        Map<Long, Long> interviewMap = new HashMap<>();
        if (!records.isEmpty()) {
            List<Long> ids = records.stream().map(Student::getId).toList();
            for (StudentStudyAggRow row : studentMapper.aggregateStudyByStudentIds(ids)) {
                studyMap.put(row.getStudentId(), row);
            }
            for (StudentCountRow row : studentMapper.countInterviewsByStudentIds(ids)) {
                interviewMap.put(row.getStudentId(), row.getTotal() == null ? 0L : row.getTotal());
            }
        }

        List<StudentListItem> items = new ArrayList<>(records.size());
        for (Student student : records) {
            StudentStudyAggRow study = studyMap.get(student.getId());
            items.add(new StudentListItem(
                    student.getId(),
                    student.getNickname(),
                    student.getAvatar(),
                    student.getMobile(),
                    student.getCreatedAt(),
                    student.getLastLoginAt(),
                    student.getStatus(),
                    study == null || study.getStudyDays() == null ? 0L : study.getStudyDays(),
                    study == null || study.getPracticeCount() == null ? 0L : study.getPracticeCount(),
                    interviewMap.getOrDefault(student.getId(), 0L)
            ));
        }
        return PageResult.of(items, pageResult.getTotal(), page, pageSize);
    }

    /** A-U02 启用 / 禁用单个学员 */
    @Transactional(rollbackFor = Exception.class)
    public void updateStatus(Long id, StudentStatusRequest request, String ip) {
        requireStudent(id);
        int status = request.getStatus();
        studentMapper.updateStatus(id, status);
        recordLog(status == STATUS_ENABLED ? "启用" : "禁用", "学员", String.valueOf(id), ip);
    }

    /** A-U03 批量启用 / 禁用（部分不存在或已删除 → 10003） */
    @Transactional(rollbackFor = Exception.class)
    public void batchStatus(StudentBatchStatusRequest request, String ip) {
        List<Long> ids = normalizeIds(request.getIds());
        ensureAllExist(ids);
        int status = request.getStatus();
        for (Long id : ids) {
            studentMapper.updateStatus(id, status);
        }
        recordLog(status == STATUS_ENABLED ? "启用" : "禁用", "学员",
                ids.size() + " 个学员", ip);
    }

    /** A-U04 删除学员（逻辑删除，练习/面试明细保留） */
    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id, String ip) {
        requireStudent(id);
        studentMapper.deleteById(id);
        recordLog("删除", "学员", String.valueOf(id), ip);
    }

    /** A-U05 批量删除学员（逻辑删除） */
    @Transactional(rollbackFor = Exception.class)
    public void batchDelete(StudentBatchIdsRequest request, String ip) {
        List<Long> ids = normalizeIds(request.getIds());
        ensureAllExist(ids);
        studentMapper.deleteBatchIds(ids);
        recordLog("删除", "学员", ids.size() + " 个学员", ip);
    }

    /** A-U06 学员详情 + 学习统计 */
    public StudentDetailResponse detail(Long id) {
        Student student = requireStudent(id);
        StudentDetailStudyRow study = studentMapper.selectStudyStats(id);
        long studyDays = study == null || study.getStudyDays() == null ? 0L : study.getStudyDays();
        long practiceCount = study == null || study.getPracticeCount() == null
                ? 0L : study.getPracticeCount();
        long accuracyRate = study == null || study.getAccuracyRate() == null
                ? 0L : study.getAccuracyRate();
        long courseCount = studentMapper.countCompletedCourses(id);
        long interviewCount = studentMapper.countInterviews(id);
        return new StudentDetailResponse(
                student.getId(),
                student.getNickname(),
                student.getAvatar(),
                student.getMobile(),
                student.getEmail(),
                student.getGender(),
                student.getCreatedAt(),
                student.getLastLoginAt(),
                student.getStatus(),
                studyDays,
                courseCount,
                practiceCount,
                accuracyRate,
                interviewCount
        );
    }

    /** A-U07 学员 AI 面试记录（分页，默认 5 条/页） */
    public PageResult<StudentInterviewItem> interviews(Long id, int page, int pageSize) {
        requireStudent(id);
        validatePage(page, pageSize);
        long total = studentMapper.countInterviews(id);
        long offset = (long) (page - 1) * pageSize;
        List<StudentInterviewRow> rows = total == 0
                ? List.of()
                : studentMapper.selectInterviews(id, offset, pageSize);
        List<StudentInterviewItem> items = new ArrayList<>(rows.size());
        for (StudentInterviewRow row : rows) {
            items.add(new StudentInterviewItem(row.getId(), row.getCompletedAt(),
                    row.getSubjectName(), row.getDifficulty(), row.getQuestionCount(),
                    row.getOverallScore()));
        }
        return PageResult.of(items, total, page, pageSize);
    }

    /** A-U08 按当前筛选导出学员列表 Excel（xlsx，Asia/Shanghai 时间格式化） */
    public StudentExportFile export(String keyword, Integer status, String ip) {
        LambdaQueryWrapper<Student> wrapper = buildFilterWrapper(keyword, status);
        wrapper.orderByDesc(Student::getCreatedAt).orderByDesc(Student::getId);
        List<Student> students = studentMapper.selectList(wrapper);
        byte[] content = buildExportWorkbook(students);
        String fileName = "学员列表_"
                + LocalDateTime.now(SHANGHAI).format(FILE_TIME_FORMATTER) + ".xlsx";
        recordLog("导出", "学员", "全部学员", ip);
        return new StudentExportFile(content, fileName);
    }

    // ============================
    // 内部辅助
    // ============================

    private byte[] buildExportWorkbook(List<Student> students) {
        SXSSFWorkbook workbook = new SXSSFWorkbook(100);
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = workbook.createSheet("学员列表");
            Row headerRow = sheet.createRow(0);
            for (int i = 0; i < EXPORT_HEADERS.length; i++) {
                headerRow.createCell(i).setCellValue(EXPORT_HEADERS[i]);
                sheet.setColumnWidth(i, 20 * 256);
            }
            int rowIndex = 1;
            for (int start = 0; start < students.size(); start += EXPORT_CHUNK_SIZE) {
                List<Student> chunk = students.subList(start,
                        Math.min(start + EXPORT_CHUNK_SIZE, students.size()));
                List<Long> ids = chunk.stream().map(Student::getId).toList();
                Map<Long, StudentStudyAggRow> studyMap = new HashMap<>();
                Map<Long, Long> interviewMap = new HashMap<>();
                for (StudentStudyAggRow row : studentMapper.aggregateStudyByStudentIds(ids)) {
                    studyMap.put(row.getStudentId(), row);
                }
                for (StudentCountRow row : studentMapper.countInterviewsByStudentIds(ids)) {
                    interviewMap.put(row.getStudentId(), row.getTotal() == null ? 0L : row.getTotal());
                }
                for (Student student : chunk) {
                    StudentStudyAggRow study = studyMap.get(student.getId());
                    long studyDays = study == null || study.getStudyDays() == null
                            ? 0L : study.getStudyDays();
                    long practiceCount = study == null || study.getPracticeCount() == null
                            ? 0L : study.getPracticeCount();
                    long accuracyRate = study == null || study.getAccuracyRate() == null
                            ? 0L : study.getAccuracyRate();
                    Row row = sheet.createRow(rowIndex++);
                    setCell(row, 0, student.getNickname());
                    setCell(row, 1, student.getMobile());
                    setCell(row, 2, student.getEmail());
                    setCell(row, 3, formatShanghaiTime(student.getCreatedAt()));
                    setCell(row, 4, formatShanghaiTime(student.getLastLoginAt()));
                    setCell(row, 5, String.valueOf(studyDays));
                    setCell(row, 6, String.valueOf(practiceCount));
                    setCell(row, 7, accuracyRate + "%");
                    setCell(row, 8, String.valueOf(interviewMap.getOrDefault(student.getId(), 0L)));
                    setCell(row, 9, Integer.valueOf(STATUS_ENABLED).equals(student.getStatus())
                            ? "已启用" : "已禁用");
                }
            }
            workbook.write(out);
            return out.toByteArray();
        } catch (IOException ex) {
            throw new BizException(ErrorCode.INTERNAL_ERROR, "导出学员列表失败，请稍后重试");
        } finally {
            workbook.dispose();
            try {
                workbook.close();
            } catch (IOException ignored) {
                // 忽略关闭异常
            }
        }
    }

    private void setCell(Row row, int columnIndex, String value) {
        row.createCell(columnIndex).setCellValue(value == null ? "" : value);
    }

    private String formatShanghaiTime(LocalDateTime utcTime) {
        if (utcTime == null) {
            return "";
        }
        return utcTime.atZone(ZoneId.of("UTC"))
                .withZoneSameInstant(SHANGHAI)
                .format(DISPLAY_TIME_FORMATTER);
    }

    private LambdaQueryWrapper<Student> buildFilterWrapper(String keyword, Integer status) {
        if (status != null && status != 0 && status != 1) {
            throw new BizException(ErrorCode.PARAM_INVALID, "状态筛选不合法");
        }
        LambdaQueryWrapper<Student> wrapper = new LambdaQueryWrapper<>();
        String trimmedKeyword = keyword == null ? "" : keyword.trim();
        if (!trimmedKeyword.isEmpty()) {
            wrapper.and(w -> w.like(Student::getNickname, trimmedKeyword)
                    .or()
                    .like(Student::getMobile, trimmedKeyword));
        }
        if (status != null) {
            wrapper.eq(Student::getStatus, status);
        }
        return wrapper;
    }

    private void validatePage(int page, int pageSize) {
        if (page < 1 || pageSize < 1 || pageSize > 100) {
            throw new BizException(ErrorCode.PARAM_INVALID, "分页参数不合法");
        }
    }

    private List<Long> normalizeIds(List<Long> rawIds) {
        if (rawIds == null || rawIds.isEmpty()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "请选择学员");
        }
        if (rawIds.size() > MAX_BATCH_SIZE) {
            throw new BizException(ErrorCode.PARAM_INVALID, "单次最多操作100个学员");
        }
        Set<Long> ids = new LinkedHashSet<>();
        for (Long id : rawIds) {
            if (id == null || id <= 0) {
                throw new BizException(ErrorCode.PARAM_INVALID, "学员ID不合法");
            }
            ids.add(id);
        }
        if (ids.size() > MAX_BATCH_SIZE) {
            throw new BizException(ErrorCode.PARAM_INVALID, "单次最多操作100个学员");
        }
        return new ArrayList<>(ids);
    }

    private void ensureAllExist(List<Long> ids) {
        List<Student> existing = studentMapper.selectBatchIds(ids);
        if (existing.size() != ids.size()) {
            throw new BizException(ErrorCode.NOT_FOUND, "部分学员不存在或已被删除");
        }
    }

    private Student requireStudent(Long id) {
        Student student = studentMapper.selectById(id);
        if (student == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "学员不存在或已删除");
        }
        return student;
    }

    private void recordLog(String action, String targetType, String targetName, String ip) {
        LoginUser currentUser = SecurityUtils.getCurrentUser();
        operationLogService.record(currentUser.userId(), currentUser.account(), action,
                targetType, targetName, ip);
    }
}
