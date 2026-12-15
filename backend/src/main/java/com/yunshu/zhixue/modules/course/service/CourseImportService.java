package com.yunshu.zhixue.modules.course.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.yunshu.zhixue.common.exception.BizException;
import com.yunshu.zhixue.common.exception.ErrorCode;
import com.yunshu.zhixue.common.response.FileErrorItem;
import com.yunshu.zhixue.modules.course.dto.CourseImportCache;
import com.yunshu.zhixue.modules.course.dto.CourseImportCacheRow;
import com.yunshu.zhixue.modules.course.dto.CourseImportConfirmResponse;
import com.yunshu.zhixue.modules.course.dto.CourseImportPreviewResponse;
import com.yunshu.zhixue.modules.course.dto.CourseImportRowPreview;
import com.yunshu.zhixue.modules.course.dto.CourseImportWarning;
import com.yunshu.zhixue.modules.course.entity.Course;
import com.yunshu.zhixue.modules.course.mapper.CourseMapper;
import com.yunshu.zhixue.modules.subject.entity.Subject;
import com.yunshu.zhixue.modules.system.service.OperationLogService;
import com.yunshu.zhixue.security.LoginUser;
import com.yunshu.zhixue.security.SecurityUtils;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.FormulaEvaluator;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * B站课程库 Excel 批量导入（A-C06 ~ A-C08）：
 * 两段式「上传预览 → 确认入库」，预览数据暂存 Redis（键含管理员 id，TTL 30min）。
 */
@Service
public class CourseImportService {

    private static final long MAX_FILE_SIZE = 5L * 1024 * 1024;
    private static final int MAX_ROW_COUNT = 2000;
    private static final int MAX_PREVIEW_ROWS = 200;
    private static final int MAX_NAME_LENGTH = 100;
    private static final int MAX_BVID_LENGTH = 20;
    private static final int MAX_URL_LENGTH = 500;
    private static final int MAX_DURATION_MINUTES = 1_000_000;
    private static final Duration PREVIEW_TTL = Duration.ofMinutes(30);
    private static final String PREVIEW_KEY_PREFIX = "course:import:preview:";
    private static final String OTHER_SUBJECT_NAME = "其他学科";

    private static final String SOURCE_BILIBILI_LABEL = "B站";
    private static final String SOURCE_OTHER_LABEL = "其他";

    private final CourseMapper courseMapper;
    private final CourseAdminService courseAdminService;
    private final StringRedisTemplate stringRedisTemplate;
    private final ObjectMapper objectMapper;
    private final OperationLogService operationLogService;

    public CourseImportService(CourseMapper courseMapper,
                               CourseAdminService courseAdminService,
                               StringRedisTemplate stringRedisTemplate,
                               ObjectMapper objectMapper,
                               OperationLogService operationLogService) {
        this.courseMapper = courseMapper;
        this.courseAdminService = courseAdminService;
        this.stringRedisTemplate = stringRedisTemplate;
        this.objectMapper = objectMapper;
        this.operationLogService = operationLogService;
    }

    /**
     * A-C06 批量导入预览：解析 Excel 并整份校验，任一行无效即整份拒绝（30005 + fileErrors）。
     */
    public CourseImportPreviewResponse preview(MultipartFile file, Long userId) {
        validateFile(file);
        String fileName = file.getOriginalFilename() == null ? "" : file.getOriginalFilename();

        List<ParsedRow> rows;
        try (InputStream inputStream = file.getInputStream()) {
            Workbook workbook;
            try {
                workbook = WorkbookFactory.create(inputStream);
            } catch (Exception ex) {
                throw new BizException(ErrorCode.FILE_INVALID, "文件内容不是有效的 Excel 文件");
            }
            try (workbook) {
                rows = parseWorkbook(workbook);
            }
        } catch (BizException ex) {
            throw ex;
        } catch (IOException ex) {
            throw new BizException(ErrorCode.FILE_INVALID, "文件内容不是有效的 Excel 文件");
        }

        // 任一行无效 → 整份拒绝，一行不写库
        List<FileErrorItem> rowErrors = new ArrayList<>();
        for (ParsedRow row : rows) {
            rowErrors.addAll(row.errors);
        }
        if (!rowErrors.isEmpty()) {
            throw BizException.ofFileErrors("导入校验失败，请修正后重新上传", rowErrors);
        }

        Map<String, Course> activeByBvid = new HashMap<>();
        Map<String, Course> activeByNameSource = new HashMap<>();
        for (Course course : courseMapper.selectAllActiveForImport()) {
            if (course.getBvid() != null && !course.getBvid().isBlank()) {
                activeByBvid.put(course.getBvid().trim().toUpperCase(Locale.ROOT), course);
            }
            if (course.getName() != null) {
                activeByNameSource.put(course.getName() + "\u0000" + course.getSource(), course);
            }
        }
        Set<String> allBvids = new HashSet<>();
        for (String bvid : courseMapper.selectAllBvidsIncludingDeleted()) {
            if (bvid != null && !bvid.isBlank()) {
                allBvids.add(bvid.trim().toUpperCase(Locale.ROOT));
            }
        }

        // 同一文件内 BV号重复：后行覆盖前行，仅入库一条（前行标记警告且不入库）
        Map<String, Integer> lastRowNumberByBvid = new HashMap<>();
        for (ParsedRow row : rows) {
            if (row.bvid != null) {
                lastRowNumberByBvid.put(bvidKey(row.bvid), row.rowNumber);
            }
        }

        List<FileErrorItem> deletedBvidErrors = new ArrayList<>();
        List<CourseImportCacheRow> effectiveRows = new ArrayList<>();
        List<CourseImportRowPreview> previewRows = new ArrayList<>();
        List<CourseImportWarning> warnings = new ArrayList<>();
        Set<Long> matchedCourseIds = new LinkedHashSet<>();
        int createCount = 0;
        int updateCount = 0;
        int warningCount = 0;

        for (ParsedRow row : rows) {
            String warningReason = row.warningReason;
            boolean duplicateSkipped = false;
            if (row.bvid != null) {
                Integer lastRowNumber = lastRowNumberByBvid.get(bvidKey(row.bvid));
                if (lastRowNumber != null && lastRowNumber != row.rowNumber) {
                    duplicateSkipped = true;
                    String duplicateReason = "BV号与第 " + lastRowNumber + " 行重复，将被后行覆盖，本行不入库";
                    warningReason = warningReason == null
                            ? duplicateReason
                            : warningReason + "；" + duplicateReason;
                }
            }

            Course matched = null;
            if (!duplicateSkipped) {
                if (row.bvid != null) {
                    matched = activeByBvid.get(bvidKey(row.bvid));
                    if (matched == null && allBvids.contains(bvidKey(row.bvid))) {
                        deletedBvidErrors.add(new FileErrorItem(row.rowNumber, "BV号",
                                "该BV号曾被已删除课程占用，无法复用"));
                        continue;
                    }
                } else {
                    matched = activeByNameSource.get(row.name + "\u0000" + row.source);
                }
            }

            String status;
            if (duplicateSkipped || warningReason != null) {
                status = "warning";
                warningCount++;
                if (warningReason != null) {
                    warnings.add(new CourseImportWarning(row.rowNumber, warningReason));
                }
            } else if (matched != null) {
                status = "update";
                updateCount++;
            } else {
                status = "create";
                createCount++;
            }

            if (!duplicateSkipped) {
                if (matched != null) {
                    matchedCourseIds.add(matched.getId());
                }
                CourseImportCacheRow cacheRow = new CourseImportCacheRow();
                cacheRow.setRowNumber(row.rowNumber);
                cacheRow.setName(row.name);
                cacheRow.setSubjectId(row.subjectId);
                cacheRow.setSubjectIds(row.subjectIds);
                cacheRow.setDurationMinutes(row.durationMinutes);
                cacheRow.setSource(row.source);
                cacheRow.setBvid(row.bvid);
                cacheRow.setCoverUrl(row.coverUrl);
                cacheRow.setLink(row.link);
                effectiveRows.add(cacheRow);
            }
            previewRows.add(new CourseImportRowPreview(row.rowNumber, row.name, row.displaySubject,
                    row.durationMinutes, row.source, sourceLabel(row.source), row.bvid,
                    row.coverUrl, row.link, status, warningReason));
        }

        if (!deletedBvidErrors.isEmpty()) {
            throw BizException.ofFileErrors("导入校验失败，请修正后重新上传", deletedBvidErrors);
        }

        int referencedCourseCount = 0;
        int referencedRouteCount = 0;
        if (!matchedCourseIds.isEmpty()) {
            List<Long> courseIds = new ArrayList<>(matchedCourseIds);
            referencedCourseCount = courseMapper.selectReferencedCourseIds(courseIds).size();
            referencedRouteCount = courseMapper.selectReferencedRouteIds(courseIds).size();
        }

        String previewToken = UUID.randomUUID().toString().replace("-", "");
        CourseImportCache cache = new CourseImportCache();
        cache.setFileName(fileName);
        cache.setRows(effectiveRows);
        try {
            String json = objectMapper.writeValueAsString(cache);
            stringRedisTemplate.opsForValue().set(previewKey(userId, previewToken), json, PREVIEW_TTL);
        } catch (Exception ex) {
            throw new BizException(ErrorCode.INTERNAL_ERROR, "生成导入预览失败，请稍后重试");
        }

        return new CourseImportPreviewResponse(
                previewToken,
                fileName,
                file.getSize(),
                rows.size(),
                createCount,
                updateCount,
                warningCount,
                referencedCourseCount,
                referencedRouteCount,
                previewRows.size() > MAX_PREVIEW_ROWS
                        ? new ArrayList<>(previewRows.subList(0, MAX_PREVIEW_ROWS))
                        : previewRows,
                warnings.size() > MAX_PREVIEW_ROWS
                        ? new ArrayList<>(warnings.subList(0, MAX_PREVIEW_ROWS))
                        : warnings
        );
    }

    /**
     * A-C07 确认导入：按预览 token 单事务批量入库并消费 token。
     */
    @Transactional(rollbackFor = Exception.class)
    public CourseImportConfirmResponse confirm(String previewToken, Long userId, String ip) {
        String token = previewToken == null ? "" : previewToken.trim();
        if (token.isEmpty()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "预览令牌不能为空");
        }
        String key = previewKey(userId, token);
        String json = stringRedisTemplate.opsForValue().get(key);
        if (json == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "导入预览已失效，请重新上传文件");
        }
        CourseImportCache cache;
        try {
            cache = objectMapper.readValue(json, CourseImportCache.class);
        } catch (Exception ex) {
            stringRedisTemplate.delete(key);
            throw new BizException(ErrorCode.NOT_FOUND, "导入预览已失效，请重新上传文件");
        }

        // 匹配快照与预览口径一致：有 BV号按 BV号命中，无 BV号按「名称 + 来源」命中
        Map<String, Course> activeByBvid = new HashMap<>();
        Map<String, Course> activeByNameSource = new HashMap<>();
        for (Course course : courseMapper.selectAllActiveForImport()) {
            if (course.getBvid() != null && !course.getBvid().isBlank()) {
                activeByBvid.put(bvidKey(course.getBvid()), course);
            }
            if (course.getName() != null) {
                activeByNameSource.put(course.getName() + "\u0000" + course.getSource(), course);
            }
        }

        int baseSortOrder = courseMapper.selectMaxSortOrder();
        int createCount = 0;
        int updateCount = 0;

        for (CourseImportCacheRow row : cache.getRows()) {
            Course matched = null;
            if (row.getBvid() != null) {
                matched = activeByBvid.get(bvidKey(row.getBvid()));
                if (matched == null && courseMapper.countByBvidIncludingDeleted(row.getBvid(), null) > 0) {
                    throw new BizException(ErrorCode.NAME_DUPLICATED,
                            "BV号「" + row.getBvid() + "」已被占用，请重新上传导入文件");
                }
            } else {
                matched = activeByNameSource.get(row.getName() + "\u0000" + row.getSource());
            }

            Course course = new Course();
            course.setName(row.getName());
            course.setCoverUrl(row.getCoverUrl());
            course.setDurationMinutes(row.getDurationMinutes());
            course.setSource(row.getSource());
            course.setLink(row.getLink());
            course.setBvid(row.getBvid());
            course.setSubjectId(row.getSubjectId());
            course.setSortOrder(baseSortOrder + row.getRowNumber());
            if (matched != null) {
                course.setId(matched.getId());
                courseMapper.updateCourseFieldsWithSort(course);
                updateCount++;
            } else {
                courseMapper.insert(course);
                createCount++;
            }
            Long courseId = matched != null ? matched.getId() : course.getId();
            courseAdminService.replaceCourseSubjects(courseId,
                    row.getSubjectIds() == null ? List.of() : row.getSubjectIds());
        }

        stringRedisTemplate.delete(key);
        int totalCount = createCount + updateCount;
        String fileName = cache.getFileName() == null ? "" : cache.getFileName();
        String summary = "批量导入「" + fileName + "」：新增" + createCount + "门，更新" + updateCount + "门";
        LoginUser currentUser = SecurityUtils.getCurrentUser();
        operationLogService.record(currentUser.userId(), currentUser.account(), "新增", "课程", summary, ip);
        return new CourseImportConfirmResponse(createCount, updateCount, totalCount);
    }

    /**
     * A-C08 下载导入模板（表头 + 1 行示例）。
     */
    public byte[] generateTemplate() {
        String[] headers = {"课程名称", "所属学科", "来源", "时长（分钟）", "BV号", "封面", "播放链接"};
        try (XSSFWorkbook workbook = new XSSFWorkbook();
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = workbook.createSheet("课程导入模板");
            Row headerRow = sheet.createRow(0);
            for (int i = 0; i < headers.length; i++) {
                headerRow.createCell(i).setCellValue(headers[i]);
                sheet.setColumnWidth(i, 24 * 256);
            }
            Row exampleRow = sheet.createRow(1);
            String[] example = {
                    "Java零基础视频教程",
                    "AI应用与智能体开发",
                    "B站",
                    "4512",
                    "BV17F411T7Ao",
                    "https://i0.hdslb.com/bfs/archive/example.jpg",
                    "https://www.bilibili.com/video/BV17F411T7Ao"
            };
            for (int i = 0; i < example.length; i++) {
                exampleRow.createCell(i).setCellValue(example[i]);
            }
            workbook.write(out);
            return out.toByteArray();
        } catch (IOException ex) {
            throw new BizException(ErrorCode.INTERNAL_ERROR, "生成导入模板失败，请稍后重试");
        }
    }

    // ============================
    // Excel 解析与校验
    // ============================

    private void validateFile(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BizException(ErrorCode.FILE_INVALID, "请选择要导入的 Excel 文件");
        }
        if (file.getSize() > MAX_FILE_SIZE) {
            throw new BizException(ErrorCode.FILE_INVALID, "文件大小不能超过5MB");
        }
        String originalName = file.getOriginalFilename();
        String lowerName = originalName == null ? "" : originalName.toLowerCase(Locale.ROOT);
        if (!lowerName.endsWith(".xlsx") && !lowerName.endsWith(".xls")) {
            throw new BizException(ErrorCode.FILE_INVALID, "仅支持 .xlsx / .xls 格式的 Excel 文件");
        }
    }

    private List<ParsedRow> parseWorkbook(Workbook workbook) {
        if (workbook.getNumberOfSheets() <= 0) {
            throw new BizException(ErrorCode.PARAM_INVALID, "Excel 文件中没有工作表");
        }
        Sheet sheet = workbook.getSheetAt(0);
        DataFormatter formatter = new DataFormatter(Locale.CHINA);
        FormulaEvaluator evaluator = workbook.getCreationHelper().createFormulaEvaluator();

        Row headerRow = null;
        int lastRowNum = sheet.getLastRowNum();
        for (int r = Math.max(sheet.getFirstRowNum(), 0); r <= lastRowNum; r++) {
            Row row = sheet.getRow(r);
            if (row != null && rowHasAnyCell(row, formatter, evaluator)) {
                headerRow = row;
                break;
            }
        }
        if (headerRow == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "Excel 表头缺失或文件内容为空");
        }

        Map<String, Integer> columns = buildColumns(headerRow, formatter, evaluator);
        List<String> missingColumns = new ArrayList<>();
        if (!columns.containsKey("name")) {
            missingColumns.add("课程名称");
        }
        if (!columns.containsKey("duration")) {
            missingColumns.add("时长（分钟）");
        }
        if (!missingColumns.isEmpty()) {
            throw new BizException(ErrorCode.PARAM_INVALID,
                    "缺少必需列：" + String.join("、", missingColumns));
        }

        Map<String, Subject> subjectByName = new LinkedHashMap<>();
        for (Subject subject : courseAdminService.loadActiveSubjects().values()) {
            subjectByName.put(subject.getName().trim(), subject);
        }

        List<ParsedRow> rows = new ArrayList<>();
        for (int r = headerRow.getRowNum() + 1; r <= lastRowNum; r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            String nameRaw = cellText(row, columns.get("name"), formatter, evaluator);
            String subjectRaw = cellText(row, columns.get("subject"), formatter, evaluator);
            String sourceRaw = cellText(row, columns.get("source"), formatter, evaluator);
            String durationRaw = cellText(row, columns.get("duration"), formatter, evaluator);
            String bvidRaw = cellText(row, columns.get("bvid"), formatter, evaluator);
            String coverRaw = cellText(row, columns.get("cover"), formatter, evaluator);
            String linkRaw = cellText(row, columns.get("link"), formatter, evaluator);
            if (nameRaw.isEmpty() && subjectRaw.isEmpty() && sourceRaw.isEmpty() && durationRaw.isEmpty()
                    && bvidRaw.isEmpty() && coverRaw.isEmpty() && linkRaw.isEmpty()) {
                continue;
            }
            if (rows.size() >= MAX_ROW_COUNT) {
                throw new BizException(ErrorCode.PARAM_INVALID,
                        "单次最多导入 " + MAX_ROW_COUNT + " 行，请分批导入");
            }

            int rowNumber = r + 1;
            ParsedRow parsed = new ParsedRow();
            parsed.rowNumber = rowNumber;
            parsed.errors = new ArrayList<>();
            parsed.name = nameRaw;
            parsed.bvid = courseAdminService.normalizeNullable(bvidRaw);
            parsed.coverUrl = courseAdminService.normalizeNullable(coverRaw);
            parsed.link = courseAdminService.normalizeNullable(linkRaw);
            parsed.source = parseSource(sourceRaw, rowNumber, parsed.errors);
            parsed.durationMinutes = parseDuration(durationRaw, rowNumber, parsed.errors);

            if (parsed.name.isEmpty()) {
                parsed.errors.add(new FileErrorItem(rowNumber, "课程名称", "课程名称不能为空"));
            } else if (parsed.name.length() > MAX_NAME_LENGTH) {
                parsed.errors.add(new FileErrorItem(rowNumber, "课程名称",
                        "课程名称不能超过" + MAX_NAME_LENGTH + "个字符"));
            }
            if (parsed.bvid != null && parsed.bvid.length() > MAX_BVID_LENGTH) {
                parsed.errors.add(new FileErrorItem(rowNumber, "BV号",
                        "BV号不能超过" + MAX_BVID_LENGTH + "个字符"));
            }
            if (parsed.coverUrl != null && parsed.coverUrl.length() > MAX_URL_LENGTH) {
                parsed.errors.add(new FileErrorItem(rowNumber, "封面",
                        "封面地址不能超过" + MAX_URL_LENGTH + "个字符"));
            }
            if (parsed.link != null && parsed.link.length() > MAX_URL_LENGTH) {
                parsed.errors.add(new FileErrorItem(rowNumber, "播放链接",
                        "播放链接不能超过" + MAX_URL_LENGTH + "个字符"));
            }

            resolveSubjects(parsed, subjectRaw, subjectByName);
            rows.add(parsed);
        }

        if (rows.isEmpty()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "文件中没有可导入的数据行");
        }
        return rows;
    }

    private void resolveSubjects(ParsedRow row, String subjectRaw, Map<String, Subject> subjectByName) {
        List<String> tokens = new ArrayList<>();
        if (subjectRaw != null && !subjectRaw.isBlank()) {
            for (String part : subjectRaw.split("[,，]")) {
                String token = part.trim();
                if (!token.isEmpty() && !tokens.contains(token)) {
                    tokens.add(token);
                }
            }
        }
        if (tokens.isEmpty()) {
            row.subjectId = null;
            row.subjectIds = List.of();
            row.displaySubject = OTHER_SUBJECT_NAME;
            return;
        }

        if (tokens.contains(OTHER_SUBJECT_NAME)) {
            row.subjectId = null;
            row.subjectIds = List.of();
            row.displaySubject = OTHER_SUBJECT_NAME;
            if (tokens.size() > 1) {
                row.warningReason = "「" + OTHER_SUBJECT_NAME + "」需单独选择，已归入其他学科";
            }
            return;
        }

        List<Subject> matched = new ArrayList<>();
        List<String> unknown = new ArrayList<>();
        for (String token : tokens) {
            Subject subject = subjectByName.get(token);
            if (subject == null) {
                unknown.add(token);
            } else {
                matched.add(subject);
            }
        }
        if (!unknown.isEmpty()) {
            row.subjectId = null;
            row.subjectIds = List.of();
            row.displaySubject = OTHER_SUBJECT_NAME;
            row.warningReason = "未识别的学科「" + String.join("、", unknown) + "」，已归入其他学科";
            return;
        }

        row.subjectId = matched.get(0).getId();
        List<Long> extras = new ArrayList<>();
        List<String> names = new ArrayList<>();
        for (Subject subject : matched) {
            names.add(subject.getName());
            if (!subject.getId().equals(row.subjectId) && !extras.contains(subject.getId())) {
                extras.add(subject.getId());
            }
        }
        row.subjectIds = extras;
        row.displaySubject = String.join("、", names);
    }

    private Integer parseDuration(String raw, int rowNumber, List<FileErrorItem> errors) {
        if (raw == null || raw.isBlank()) {
            errors.add(new FileErrorItem(rowNumber, "时长（分钟）", "时长不能为空"));
            return null;
        }
        try {
            BigDecimal value = new BigDecimal(raw.trim().replace(",", ""));
            int minutes = value.intValueExact();
            if (minutes <= 0 || minutes > MAX_DURATION_MINUTES) {
                throw new ArithmeticException("out of range");
            }
            return minutes;
        } catch (NumberFormatException | ArithmeticException ex) {
            errors.add(new FileErrorItem(rowNumber, "时长（分钟）",
                    "时长必须为 1-" + MAX_DURATION_MINUTES + " 之间的整数（分钟）"));
            return null;
        }
    }

    private Integer parseSource(String raw, int rowNumber, List<FileErrorItem> errors) {
        if (raw == null || raw.isBlank()) {
            return 1;
        }
        String value = raw.trim().toLowerCase(Locale.ROOT);
        if ("b站".equals(value) || "bilibili".equals(value) || "1".equals(value)) {
            return 1;
        }
        if ("其他".equals(value) || "other".equals(value) || "2".equals(value)) {
            return 2;
        }
        errors.add(new FileErrorItem(rowNumber, "来源", "来源只能为「B站」或「其他」（留空默认 B站）"));
        return null;
    }

    private Map<String, Integer> buildColumns(Row headerRow, DataFormatter formatter,
                                              FormulaEvaluator evaluator) {
        Map<String, Integer> columns = new HashMap<>();
        short lastCellNum = headerRow.getLastCellNum();
        for (int c = 0; c < lastCellNum; c++) {
            String normalized = normalizeHeader(cellText(headerRow, c, formatter, evaluator));
            String key = mapHeaderKey(normalized);
            if (key != null && !columns.containsKey(key)) {
                columns.put(key, c);
            }
        }
        return columns;
    }

    private String normalizeHeader(String raw) {
        if (raw == null) {
            return "";
        }
        return raw.replace("﻿", "")
                .replace('　', ' ')
                .replace('（', '(')
                .replace('）', ')')
                .replaceAll("\\s+", "")
                .toLowerCase(Locale.ROOT);
    }

    private String mapHeaderKey(String normalized) {
        return switch (normalized) {
            case "课程名称", "课程名", "课程标题" -> "name";
            case "所属学科", "学科" -> "subject";
            case "来源", "课程来源" -> "source";
            case "时长(分钟)", "时长", "时长分钟" -> "duration";
            case "bv号", "bvid" -> "bvid";
            case "封面", "封面图片", "封面url", "封面图" -> "cover";
            case "播放链接", "课程链接", "链接" -> "link";
            default -> null;
        };
    }

    private boolean rowHasAnyCell(Row row, DataFormatter formatter, FormulaEvaluator evaluator) {
        short lastCellNum = row.getLastCellNum();
        for (int c = 0; c < lastCellNum; c++) {
            if (!cellText(row, c, formatter, evaluator).isEmpty()) {
                return true;
            }
        }
        return false;
    }

    private String cellText(Row row, Integer columnIndex, DataFormatter formatter,
                            FormulaEvaluator evaluator) {
        if (columnIndex == null) {
            return "";
        }
        Cell cell = row.getCell(columnIndex);
        if (cell == null) {
            return "";
        }
        try {
            String value = formatter.formatCellValue(cell, evaluator);
            return value == null ? "" : value.trim();
        } catch (Exception ex) {
            try {
                String value = formatter.formatCellValue(cell);
                return value == null ? "" : value.trim();
            } catch (Exception inner) {
                return "";
            }
        }
    }

    private String bvidKey(String bvid) {
        return bvid.trim().toUpperCase(Locale.ROOT);
    }

    private String sourceLabel(Integer source) {
        return Integer.valueOf(2).equals(source) ? SOURCE_OTHER_LABEL : SOURCE_BILIBILI_LABEL;
    }

    private String previewKey(Long userId, String token) {
        return PREVIEW_KEY_PREFIX + userId + ":" + token;
    }

    private static class ParsedRow {
        int rowNumber;
        String name;
        String displaySubject;
        Long subjectId;
        List<Long> subjectIds;
        Integer durationMinutes;
        Integer source;
        String bvid;
        String coverUrl;
        String link;
        String warningReason;
        List<FileErrorItem> errors;
    }
}
