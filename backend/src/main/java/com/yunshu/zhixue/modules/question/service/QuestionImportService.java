package com.yunshu.zhixue.modules.question.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yunshu.zhixue.common.exception.BizException;
import com.yunshu.zhixue.common.exception.ErrorCode;
import com.yunshu.zhixue.common.response.FileErrorItem;
import com.yunshu.zhixue.modules.question.dto.QuestionExportFile;
import com.yunshu.zhixue.modules.question.dto.QuestionImportCache;
import com.yunshu.zhixue.modules.question.dto.QuestionImportCacheOption;
import com.yunshu.zhixue.modules.question.dto.QuestionImportCacheRow;
import com.yunshu.zhixue.modules.question.dto.QuestionImportConfirmResponse;
import com.yunshu.zhixue.modules.question.dto.QuestionImportPreviewResponse;
import com.yunshu.zhixue.modules.question.dto.QuestionImportWarning;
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
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.FormulaEvaluator;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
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
 * 题库 Excel 导入 / 导出 / 模板（A-Q12 ~ A-Q15）。
 */
@Service
public class QuestionImportService {

    private static final long MAX_FILE_SIZE = 5L * 1024 * 1024;
    private static final int MAX_IMPORT_ROWS = 500;
    private static final int MAX_EXPORT_ROWS = 10000;
    private static final int MAX_PREVIEW_WARNINGS = 200;
    private static final int MAX_CONTENT_LENGTH = 2000;
    private static final int MAX_OPTION_LENGTH = 500;
    private static final int MAX_TAGS_LENGTH = 255;
    private static final Duration PREVIEW_TTL = Duration.ofMinutes(30);
    private static final String PREVIEW_KEY_PREFIX = "question:import:preview:";

    private static final ZoneId SHANGHAI = ZoneId.of("Asia/Shanghai");
    private static final DateTimeFormatter FILE_TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    private static final String[] EXPORT_HEADERS = {
            "学科", "阶段", "题干", "题型", "难度",
            "选项A", "选项B", "选项C", "选项D", "选项E", "选项F",
            "正确答案", "解析", "标签"
    };

    private final QuestionMapper questionMapper;
    private final QuestionOptionMapper questionOptionMapper;
    private final QuestionAdminService questionAdminService;
    private final SubjectMapper subjectMapper;
    private final StageMapper stageMapper;
    private final StringRedisTemplate stringRedisTemplate;
    private final ObjectMapper objectMapper;
    private final OperationLogService operationLogService;

    public QuestionImportService(QuestionMapper questionMapper,
                                 QuestionOptionMapper questionOptionMapper,
                                 QuestionAdminService questionAdminService,
                                 SubjectMapper subjectMapper,
                                 StageMapper stageMapper,
                                 StringRedisTemplate stringRedisTemplate,
                                 ObjectMapper objectMapper,
                                 OperationLogService operationLogService) {
        this.questionMapper = questionMapper;
        this.questionOptionMapper = questionOptionMapper;
        this.questionAdminService = questionAdminService;
        this.subjectMapper = subjectMapper;
        this.stageMapper = stageMapper;
        this.stringRedisTemplate = stringRedisTemplate;
        this.objectMapper = objectMapper;
        this.operationLogService = operationLogService;
    }

    /**
     * A-Q12 导入预览：解析并整份校验，任一行无效即整份拒绝（30005 + fileErrors）。
     */
    public QuestionImportPreviewResponse preview(MultipartFile file, Long userId) {
        validateFile(file);
        String fileName = file.getOriginalFilename() == null ? "" : file.getOriginalFilename();
        List<QuestionImportCacheRow> parsedRows;
        List<FileErrorItem> allErrors = new ArrayList<>();
        List<QuestionImportWarning> allWarnings = new ArrayList<>();
        int warningRowCount = 0;

        try (InputStream inputStream = file.getInputStream()) {
            Workbook workbook;
            try {
                workbook = WorkbookFactory.create(inputStream);
            } catch (Exception ex) {
                throw new BizException(ErrorCode.FILE_INVALID, "文件内容不是有效的 Excel 文件");
            }
            try (workbook) {
                Sheet sheet = workbook.getSheetAt(0);
                if (sheet == null) {
                    throw new BizException(ErrorCode.PARAM_INVALID, "Excel 文件中没有工作表");
                }
                DataFormatter formatter = new DataFormatter(Locale.CHINA);
                FormulaEvaluator evaluator = workbook.getCreationHelper().createFormulaEvaluator();

                Row headerRow = findHeaderRow(sheet, formatter, evaluator);
                if (headerRow == null) {
                    throw new BizException(ErrorCode.PARAM_INVALID, "Excel 表头缺失或文件内容为空");
                }
                Map<String, Integer> columns = buildColumns(headerRow, formatter, evaluator);
                List<String> missing = new ArrayList<>();
                if (!columns.containsKey("subject")) {
                    missing.add("学科");
                }
                if (!columns.containsKey("stage")) {
                    missing.add("阶段");
                }
                if (!columns.containsKey("content")) {
                    missing.add("题干");
                }
                if (!columns.containsKey("type")) {
                    missing.add("题型");
                }
                if (!columns.containsKey("difficulty")) {
                    missing.add("难度");
                }
                if (!missing.isEmpty()) {
                    throw new BizException(ErrorCode.PARAM_INVALID,
                            "缺少必需列：" + String.join("、", missing));
                }

                Map<String, Subject> subjectByName = new HashMap<>();
                for (Subject subject : subjectMapper.selectList(new LambdaQueryWrapper<Subject>()
                        .orderByAsc(Subject::getSortOrder).orderByAsc(Subject::getId))) {
                    subjectByName.put(subject.getName().trim(), subject);
                }
                Map<String, Stage> stageBySubjectAndName = new HashMap<>();
                for (Stage stage : stageMapper.selectList(new LambdaQueryWrapper<Stage>()
                        .orderByAsc(Stage::getSortOrder).orderByAsc(Stage::getId))) {
                    stageBySubjectAndName.put(stage.getSubjectId() + "\u0000" + stage.getName().trim(), stage);
                }

                parsedRows = new ArrayList<>();
                int lastRowNum = sheet.getLastRowNum();
                for (int r = headerRow.getRowNum() + 1; r <= lastRowNum; r++) {
                    Row row = sheet.getRow(r);
                    if (row == null) {
                        continue;
                    }
                    Map<String, String> values = readRowValues(row, columns, formatter, evaluator);
                    if (isBlankRow(values)) {
                        continue;
                    }
                    if (parsedRows.size() >= MAX_IMPORT_ROWS) {
                        throw new BizException(ErrorCode.PARAM_INVALID,
                                "单次最多导入 " + MAX_IMPORT_ROWS + " 道题目");
                    }
                    int rowNumber = r + 1;
                    List<FileErrorItem> rowErrors = new ArrayList<>();
                    List<String> rowWarnings = new ArrayList<>();
                    QuestionImportCacheRow parsed = parseRow(rowNumber, values, subjectByName,
                            stageBySubjectAndName, rowErrors, rowWarnings);
                    if (!rowErrors.isEmpty()) {
                        allErrors.addAll(rowErrors);
                    }
                    if (!rowWarnings.isEmpty()) {
                        warningRowCount++;
                        allWarnings.add(new QuestionImportWarning(rowNumber,
                                String.join("；", rowWarnings)));
                    }
                    parsedRows.add(parsed);
                }

                if (parsedRows.isEmpty()) {
                    throw new BizException(ErrorCode.PARAM_INVALID, "文件中没有可导入的数据行");
                }
            }
        } catch (BizException ex) {
            throw ex;
        } catch (IOException ex) {
            throw new BizException(ErrorCode.FILE_INVALID, "文件内容不是有效的 Excel 文件");
        }

        if (!allErrors.isEmpty()) {
            throw BizException.ofFileErrors("导入校验失败，请修正后重新上传", allErrors);
        }

        String previewToken = UUID.randomUUID().toString().replace("-", "");
        QuestionImportCache cache = new QuestionImportCache();
        cache.setFileName(fileName);
        cache.setRows(parsedRows);
        try {
            String json = objectMapper.writeValueAsString(cache);
            stringRedisTemplate.opsForValue().set(previewKey(userId, previewToken), json, PREVIEW_TTL);
        } catch (Exception ex) {
            throw new BizException(ErrorCode.INTERNAL_ERROR, "生成导入预览失败，请稍后重试");
        }

        List<QuestionImportWarning> warnings = allWarnings.size() > MAX_PREVIEW_WARNINGS
                ? new ArrayList<>(allWarnings.subList(0, MAX_PREVIEW_WARNINGS))
                : allWarnings;
        return new QuestionImportPreviewResponse(
                previewToken,
                fileName,
                file.getSize(),
                parsedRows.size(),
                parsedRows.size(),
                warningRowCount,
                warnings
        );
    }

    /**
     * A-Q13 确认导入：按预览 token 单事务批量入库并消费 token。
     */
    @Transactional(rollbackFor = Exception.class)
    public QuestionImportConfirmResponse confirm(String previewToken, Long userId, String ip) {
        String token = previewToken == null ? "" : previewToken.trim();
        if (token.isEmpty()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "预览令牌不能为空");
        }
        String key = previewKey(userId, token);
        String json = stringRedisTemplate.opsForValue().get(key);
        if (json == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "导入预览已失效，请重新上传文件");
        }
        QuestionImportCache cache;
        try {
            cache = objectMapper.readValue(json, QuestionImportCache.class);
        } catch (Exception ex) {
            stringRedisTemplate.delete(key);
            throw new BizException(ErrorCode.NOT_FOUND, "导入预览已失效，请重新上传文件");
        }

        int totalCount = 0;
        Map<String, Long> resolvedStageIds = new HashMap<>();
        for (QuestionImportCacheRow row : cache.getRows()) {
            Long stageId = row.getStageId();
            if (stageId == null) {
                if (row.getSubjectId() == null || row.getStageName() == null
                        || row.getStageName().isBlank()) {
                    throw new BizException(ErrorCode.PARAM_INVALID,
                            "导入预览缺少学科或阶段信息，请重新上传导入文件");
                }
                String stageKey = row.getSubjectId() + "\u0000" + row.getStageName();
                stageId = resolvedStageIds.get(stageKey);
                if (stageId == null) {
                    stageId = resolveOrCreateStage(row.getSubjectId(), row.getStageName());
                    resolvedStageIds.put(stageKey, stageId);
                }
            }
            Question question = new Question();
            question.setStageId(stageId);
            question.setType(row.getType());
            question.setDifficulty(row.getDifficulty());
            question.setContent(row.getContent());
            question.setAnswer(row.getAnswer());
            question.setAnalysis(row.getAnalysis());
            question.setTags(row.getTags());
            question.setStatus(3);
            question.setRejectReason(null);
            questionMapper.insert(question);
            for (QuestionImportCacheOption option : row.getOptions()) {
                QuestionOption entity = new QuestionOption();
                entity.setQuestionId(question.getId());
                entity.setOptionKey(option.getOptionKey());
                entity.setOptionText(option.getContent());
                entity.setIsCorrect(option.isCorrect() ? 1 : 0);
                entity.setSortOrder(option.getSortOrder());
                questionOptionMapper.insert(entity);
            }
            totalCount++;
        }

        stringRedisTemplate.delete(key);
        String fileName = cache.getFileName() == null ? "" : cache.getFileName();
        recordLog("新增", "题目", "批量导入「" + fileName + "」：成功" + totalCount + "道", ip);
        return new QuestionImportConfirmResponse(totalCount);
    }

    /**
     * A-Q14 下载导入模板（14 列表头 + 四种题型各 1 行示例）。
     */
    public byte[] generateTemplate() {
        try (XSSFWorkbook workbook = new XSSFWorkbook();
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = workbook.createSheet("题目导入模板");
            Row headerRow = sheet.createRow(0);
            for (int i = 0; i < EXPORT_HEADERS.length; i++) {
                headerRow.createCell(i).setCellValue(EXPORT_HEADERS[i]);
                sheet.setColumnWidth(i, 20 * 256);
            }
            String[][] examples = {
                    {"AI应用与智能体开发", "AI应用开发基础", "下列哪种集合类型不允许存储重复元素？", "单选", "简单",
                            "List", "Set", "Map", "Queue", "", "", "B",
                            "Set 集合中的元素唯一，不允许重复存储。", "Java基础,集合框架"},
                    {"AI应用与智能体开发", "AI应用开发基础", "以下哪些属于 Python 的基本数据类型？", "多选", "中等",
                            "list", "tuple", "dict", "array", "", "", "A,B,C",
                            "list、tuple、dict 均为 Python 内置基本数据类型，array 需要通过模块引入。", "Python基础"},
                    {"AI应用与智能体开发", "AI应用开发基础", "Redis 是单线程模型，因此不需要考虑线程安全问题。", "判断", "简单",
                            "", "", "", "", "", "", "错误",
                            "Redis 核心命令执行是单线程的，但涉及多客户端并发访问与共享资源时仍需关注线程安全问题。", "Redis"},
                    {"AI应用与智能体开发", "AI应用开发基础", "请简述方法重载与方法重写的区别。", "简答", "中等",
                            "", "", "", "", "", "",
                            "方法重载发生在同一个类中，方法名相同、参数列表不同；方法重写发生在子类与父类之间，方法签名相同，子类重新实现父类方法。",
                            "考察面向对象中多态相关概念。", "Java基础,面向对象"}
            };
            for (int r = 0; r < examples.length; r++) {
                Row row = sheet.createRow(r + 1);
                for (int c = 0; c < examples[r].length; c++) {
                    row.createCell(c).setCellValue(examples[r][c]);
                }
            }
            workbook.write(out);
            return out.toByteArray();
        } catch (IOException ex) {
            throw new BizException(ErrorCode.INTERNAL_ERROR, "生成导入模板失败，请稍后重试");
        }
    }

    /**
     * A-Q15 按筛选导出 Excel（列结构与导入 14 列一致、可回灌；单次上限 1 万行）。
     */
    public QuestionExportFile exportExcel(String keyword, Long subjectId, Long stageId,
                                          Integer type, Integer difficulty, Integer status, String ip) {
        LambdaQueryWrapper<Question> wrapper = questionAdminService.buildFilterWrapper(
                keyword, subjectId, stageId, type, difficulty, status);
        if (wrapper == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "筛选参数不合法");
        }
        wrapper.orderByAsc(Question::getId).last("LIMIT " + (MAX_EXPORT_ROWS + 1));
        List<Question> questions = questionMapper.selectList(wrapper);
        if (questions.size() > MAX_EXPORT_ROWS) {
            throw new BizException(ErrorCode.PARAM_INVALID, "导出数据超过10000条，请缩小筛选范围");
        }

        Map<Long, Stage> stageMap = new HashMap<>();
        Map<Long, Subject> subjectMap = new HashMap<>();
        Set<Long> stageIds = new LinkedHashSet<>();
        for (Question question : questions) {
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
        Map<Long, List<QuestionOption>> optionsByQuestion = loadOptionsByQuestion(questions);

        byte[] content = writeExportWorkbook(questions, stageMap, subjectMap, optionsByQuestion);
        String fileName = "questions_export_"
                + LocalDateTime.now(SHANGHAI).format(FILE_TIME_FORMATTER) + ".xlsx";
        recordLog("导出", "题目", "导出题目 " + questions.size() + " 道", ip);
        return new QuestionExportFile(content, fileName);
    }

    // ============================
    // Excel 解析辅助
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

    private Row findHeaderRow(Sheet sheet, DataFormatter formatter, FormulaEvaluator evaluator) {
        for (int r = Math.max(sheet.getFirstRowNum(), 0); r <= sheet.getLastRowNum(); r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            short lastCellNum = row.getLastCellNum();
            for (int c = 0; c < lastCellNum; c++) {
                if (!cellText(row, c, formatter, evaluator).isEmpty()) {
                    return row;
                }
            }
        }
        return null;
    }

    private Map<String, Integer> buildColumns(Row headerRow, DataFormatter formatter,
                                              FormulaEvaluator evaluator) {
        Map<String, Integer> columns = new HashMap<>();
        short lastCellNum = headerRow.getLastCellNum();
        for (int c = 0; c < lastCellNum; c++) {
            String key = mapHeaderKey(normalizeHeader(cellText(headerRow, c, formatter, evaluator)));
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
            case "题干", "题目" -> "content";
            case "学科", "所属学科" -> "subject";
            case "阶段" -> "stage";
            case "题型", "类型" -> "type";
            case "难度" -> "difficulty";
            case "选项a" -> "optionA";
            case "选项b" -> "optionB";
            case "选项c" -> "optionC";
            case "选项d" -> "optionD";
            case "选项e" -> "optionE";
            case "选项f" -> "optionF";
            case "正确答案", "答案" -> "answer";
            case "解析" -> "analysis";
            case "标签" -> "tags";
            default -> null;
        };
    }

    private Map<String, String> readRowValues(Row row, Map<String, Integer> columns,
                                              DataFormatter formatter, FormulaEvaluator evaluator) {
        Map<String, String> values = new HashMap<>();
        String[] keys = {"subject", "stage", "content", "type", "difficulty", "optionA", "optionB",
                "optionC", "optionD", "optionE", "optionF", "answer", "analysis", "tags"};
        for (String key : keys) {
            Integer column = columns.get(key);
            values.put(key, column == null ? "" : cellText(row, column, formatter, evaluator));
        }
        return values;
    }

    private boolean isBlankRow(Map<String, String> values) {
        for (String value : values.values()) {
            if (value != null && !value.isEmpty()) {
                return false;
            }
        }
        return true;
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

    private String cellText(Row row, int columnIndex, DataFormatter formatter,
                            FormulaEvaluator evaluator) {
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

    private QuestionImportCacheRow parseRow(int rowNumber, Map<String, String> values,
                                            Map<String, Subject> subjectByName,
                                            Map<String, Stage> stageBySubjectAndName,
                                            List<FileErrorItem> errors,
                                            List<String> warnings) {
        QuestionImportCacheRow row = new QuestionImportCacheRow();
        row.setRowNumber(rowNumber);

        String content = values.getOrDefault("content", "").trim();
        if (content.isEmpty()) {
            errors.add(new FileErrorItem(rowNumber, "题干", "题干不能为空"));
        } else if (content.length() > MAX_CONTENT_LENGTH) {
            errors.add(new FileErrorItem(rowNumber, "题干", "题干不能超过2000个字符"));
        }
        row.setContent(content);

        String subjectName = values.getOrDefault("subject", "").trim();
        String stageName = values.getOrDefault("stage", "").trim();
        Subject subject = null;
        if (subjectName.isEmpty()) {
            errors.add(new FileErrorItem(rowNumber, "学科", "学科不能为空"));
        } else {
            subject = subjectByName.get(subjectName);
            if (subject == null) {
                errors.add(new FileErrorItem(rowNumber, "学科",
                        "学科「" + subjectName + "」不存在或已删除"));
            }
        }
        if (subject != null) {
            row.setSubjectId(subject.getId());
        }
        row.setStageName(stageName);
        if (stageName.isEmpty()) {
            errors.add(new FileErrorItem(rowNumber, "阶段", "阶段不能为空"));
        } else if (stageName.length() > 50) {
            errors.add(new FileErrorItem(rowNumber, "阶段", "阶段名称不能超过50个字符"));
        } else if (subject != null) {
            Stage stage = stageBySubjectAndName.get(subject.getId() + "\u0000" + stageName);
            if (stage != null) {
                row.setStageId(stage.getId());
            } else {
                warnings.add("阶段「" + stageName + "」不存在，导入时将自动创建");
            }
        }

        Integer type = parseType(values.getOrDefault("type", "").trim());
        if (type == null) {
            errors.add(new FileErrorItem(rowNumber, "题型",
                    "题型只能为 单选/多选/判断/简答"));
        }
        row.setType(type);

        Integer difficulty = parseDifficulty(values.getOrDefault("difficulty", "").trim());
        if (difficulty == null) {
            errors.add(new FileErrorItem(rowNumber, "难度",
                    "难度只能为 简单/中等/困难 或 1/2/3"));
        }
        row.setDifficulty(difficulty);

        String analysis = values.getOrDefault("analysis", "").trim();
        row.setAnalysis(analysis.isEmpty() ? null : analysis);

        List<FileErrorItem> tagErrors = new ArrayList<>();
        String tags = normalizeTagsForImport(values.getOrDefault("tags", ""), rowNumber, tagErrors);
        if (!tagErrors.isEmpty()) {
            errors.addAll(tagErrors);
        }
        row.setTags(tags);

        String[] optionValues = {
                values.getOrDefault("optionA", "").trim(),
                values.getOrDefault("optionB", "").trim(),
                values.getOrDefault("optionC", "").trim(),
                values.getOrDefault("optionD", "").trim(),
                values.getOrDefault("optionE", "").trim(),
                values.getOrDefault("optionF", "").trim()
        };
        boolean hasOptionValue = false;
        for (String optionValue : optionValues) {
            if (!optionValue.isEmpty()) {
                hasOptionValue = true;
                break;
            }
        }
        String answerRaw = values.getOrDefault("answer", "");
        String answerTrim = answerRaw == null ? "" : answerRaw.trim();

        if (type == null) {
            return row;
        }
        if (type == 1 || type == 2) {
            List<String> filledLetters = new ArrayList<>();
            List<String> filledContents = new ArrayList<>();
            for (int i = 0; i < optionValues.length; i++) {
                String optionText = optionValues[i];
                if (optionText.isEmpty()) {
                    continue;
                }
                String letter = String.valueOf((char) ('A' + i));
                if (optionText.length() > MAX_OPTION_LENGTH) {
                    errors.add(new FileErrorItem(rowNumber, "选项" + letter,
                            "选项" + letter + "不能超过500个字符"));
                }
                filledLetters.add(letter);
                filledContents.add(optionText);
            }
            if (filledLetters.size() < 2) {
                errors.add(new FileErrorItem(rowNumber, "选项",
                        "单选/多选题至少需要填写2个选项"));
            }
            Set<Character> answerLetters = new LinkedHashSet<>();
            boolean answerValid = true;
            if (answerTrim.isEmpty()) {
                errors.add(new FileErrorItem(rowNumber, "正确答案", "正确答案不能为空"));
                answerValid = false;
            } else {
                String compact = answerTrim.toUpperCase(Locale.ROOT)
                        .replaceAll("[,，、;；\\s]+", "");
                if (compact.isEmpty()) {
                    errors.add(new FileErrorItem(rowNumber, "正确答案", "正确答案不能为空"));
                    answerValid = false;
                } else {
                    for (int i = 0; i < compact.length(); i++) {
                        char ch = compact.charAt(i);
                        if (ch < 'A' || ch > 'F') {
                            answerValid = false;
                            break;
                        }
                        answerLetters.add(ch);
                    }
                    if (!answerValid) {
                        errors.add(new FileErrorItem(rowNumber, "正确答案",
                                "正确答案只能包含选项字母 A-F"));
                    } else {
                        for (Character letter : answerLetters) {
                            if (!filledLetters.contains(String.valueOf(letter))) {
                                errors.add(new FileErrorItem(rowNumber, "正确答案",
                                        "正确答案必须为已填写的选项列字母（"
                                                + String.join("", filledLetters) + "）"));
                                answerValid = false;
                                break;
                            }
                        }
                    }
                }
            }
            if (type == 1 && answerValid && answerLetters.size() != 1) {
                errors.add(new FileErrorItem(rowNumber, "正确答案",
                        "单选题正确答案必须且只能为1个选项"));
                answerValid = false;
            }
            if (type == 2 && answerValid && answerLetters.isEmpty()) {
                errors.add(new FileErrorItem(rowNumber, "正确答案", "多选题至少需要1个正确答案"));
                answerValid = false;
            }
            List<QuestionImportCacheOption> options = new ArrayList<>();
            for (int i = 0; i < filledContents.size(); i++) {
                QuestionImportCacheOption option = new QuestionImportCacheOption();
                option.setOptionKey(String.valueOf((char) ('A' + i)));
                option.setContent(filledContents.get(i));
                option.setCorrect(answerValid && answerLetters.contains(filledLetters.get(i).charAt(0)));
                option.setSortOrder(i + 1);
                options.add(option);
            }
            row.setOptions(options);
            row.setAnswer(null);
        } else if (type == 3) {
            if (hasOptionValue) {
                warnings.add("判断/简答题填写了选项列，已忽略");
            }
            String normalized = normalizeJudgeAnswer(answerTrim);
            if (normalized == null) {
                errors.add(new FileErrorItem(rowNumber, "正确答案",
                        "判断题正确答案只能为 正确/错误（对/错、是/否、√/×、T/F）"));
            }
            row.setAnswer(normalized);
            row.setOptions(List.of());
        } else {
            if (hasOptionValue) {
                warnings.add("判断/简答题填写了选项列，已忽略");
            }
            row.setAnswer(answerTrim.isEmpty() ? null : answerRaw.trim());
            row.setOptions(List.of());
        }
        return row;
    }

    private Integer parseType(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        return switch (raw.trim()) {
            case "单选", "单选题" -> 1;
            case "多选", "多选题" -> 2;
            case "判断", "判断题" -> 3;
            case "简答", "简答题" -> 4;
            default -> null;
        };
    }

    private Integer parseDifficulty(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String value = raw.trim();
        return switch (value) {
            case "简单", "易", "1" -> 1;
            case "中等", "中", "2" -> 2;
            case "困难", "难", "3" -> 3;
            default -> null;
        };
    }

    private String normalizeJudgeAnswer(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String value = raw.trim();
        String lower = value.toLowerCase(Locale.ROOT);
        if ("正确".equals(value) || "对".equals(value) || "是".equals(value)
                || "√".equals(value) || "✓".equals(value)
                || "t".equals(lower) || "true".equals(lower)) {
            return "正确";
        }
        if ("错误".equals(value) || "错".equals(value) || "否".equals(value)
                || "×".equals(value) || "✗".equals(value) || "x".equals(lower)
                || "f".equals(lower) || "false".equals(lower)) {
            return "错误";
        }
        return null;
    }

    private String normalizeTagsForImport(String raw, int rowNumber, List<FileErrorItem> errors) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        Set<String> tags = new LinkedHashSet<>();
        for (String part : raw.split("[,，、;；]")) {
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
            errors.add(new FileErrorItem(rowNumber, "标签", "标签总长度不能超过255个字符"));
            return null;
        }
        return joined;
    }

    // ============================
    // 导出辅助
    // ============================

    private Map<Long, List<QuestionOption>> loadOptionsByQuestion(List<Question> questions) {
        Map<Long, List<QuestionOption>> result = new HashMap<>();
        if (questions.isEmpty()) {
            return result;
        }
        List<Long> ids = questions.stream().map(Question::getId).toList();
        int chunkSize = 500;
        for (int start = 0; start < ids.size(); start += chunkSize) {
            List<Long> chunk = ids.subList(start, Math.min(start + chunkSize, ids.size()));
            List<QuestionOption> rows = questionOptionMapper.selectList(
                    new LambdaQueryWrapper<QuestionOption>()
                            .in(QuestionOption::getQuestionId, chunk)
                            .orderByAsc(QuestionOption::getQuestionId)
                            .orderByAsc(QuestionOption::getSortOrder)
                            .orderByAsc(QuestionOption::getOptionKey));
            for (QuestionOption option : rows) {
                result.computeIfAbsent(option.getQuestionId(), key -> new ArrayList<>()).add(option);
            }
        }
        for (List<QuestionOption> list : result.values()) {
            list.sort((a, b) -> {
                int cmp = Integer.compare(a.getSortOrder() == null ? 0 : a.getSortOrder(),
                        b.getSortOrder() == null ? 0 : b.getSortOrder());
                if (cmp != 0) {
                    return cmp;
                }
                return String.valueOf(a.getOptionKey()).compareTo(String.valueOf(b.getOptionKey()));
            });
        }
        return result;
    }

    private byte[] writeExportWorkbook(List<Question> questions,
                                       Map<Long, Stage> stageMap,
                                       Map<Long, Subject> subjectMap,
                                       Map<Long, List<QuestionOption>> optionsByQuestion) {
        SXSSFWorkbook workbook = new SXSSFWorkbook(100);
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = workbook.createSheet("题目");
            Row headerRow = sheet.createRow(0);
            for (int i = 0; i < EXPORT_HEADERS.length; i++) {
                headerRow.createCell(i).setCellValue(EXPORT_HEADERS[i]);
                sheet.setColumnWidth(i, 20 * 256);
            }
            int rowIndex = 1;
            for (Question question : questions) {
                Row row = sheet.createRow(rowIndex++);
                Stage stage = stageMap.get(question.getStageId());
                Subject subject = stage == null ? null : subjectMap.get(stage.getSubjectId());
                setCell(row, 0, subject == null ? "" : subject.getName());
                setCell(row, 1, stage == null ? "" : stage.getName());
                setCell(row, 2, question.getContent());
                setCell(row, 3, typeLabel(question.getType()));
                setCell(row, 4, difficultyLabel(question.getDifficulty()));

                int type = question.getType() == null ? 0 : question.getType();
                if (type == 1 || type == 2) {
                    List<QuestionOption> options = optionsByQuestion.getOrDefault(
                            question.getId(), List.of());
                    List<String> correctLetters = new ArrayList<>();
                    int optionIndex = 0;
                    for (QuestionOption option : options) {
                        if (optionIndex >= 6) {
                            break;
                        }
                        setCell(row, 5 + optionIndex, option.getOptionText());
                        if (Integer.valueOf(1).equals(option.getIsCorrect())) {
                            correctLetters.add(String.valueOf((char) ('A' + optionIndex)));
                        }
                        optionIndex++;
                    }
                    setCell(row, 11, String.join(",", correctLetters));
                } else {
                    setCell(row, 11, question.getAnswer());
                }
                setCell(row, 12, question.getAnalysis());
                setCell(row, 13, question.getTags());
            }
            workbook.write(out);
            return out.toByteArray();
        } catch (IOException ex) {
            throw new BizException(ErrorCode.INTERNAL_ERROR, "导出题目失败，请稍后重试");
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

    private String typeLabel(Integer type) {
        if (type == null) {
            return "";
        }
        return switch (type) {
            case 1 -> "单选";
            case 2 -> "多选";
            case 3 -> "判断";
            case 4 -> "简答";
            default -> "";
        };
    }

    private String difficultyLabel(Integer difficulty) {
        if (difficulty == null) {
            return "";
        }
        return switch (difficulty) {
            case 1 -> "简单";
            case 2 -> "中等";
            case 3 -> "困难";
            default -> "";
        };
    }

    /**
     * 导入确认时定位阶段：不存在则自动创建（同一学科下重名复用/恢复已删除记录）。
     */
    private Long resolveOrCreateStage(Long subjectId, String stageName) {
        Subject subject = subjectMapper.selectById(subjectId);
        if (subject == null) {
            throw new BizException(ErrorCode.PARAM_INVALID,
                    "学科不存在或已删除，请重新上传导入文件");
        }
        Stage existing = stageMapper.selectBySubjectAndNameIncludingDeleted(subjectId, stageName);
        int nextSortOrder = stageMapper.selectMaxSortOrder(subjectId) + 1;
        String defaultIcon = defaultStageIcon(subject);
        if (existing != null) {
            if (!Integer.valueOf(0).equals(existing.getDeleteFlag())) {
                String subjectIcon = subject.getIcon() == null ? "" : subject.getIcon().trim();
                String restoreIcon = existing.getIcon();
                if (restoreIcon == null || restoreIcon.isBlank() || restoreIcon.trim().equals(subjectIcon)) {
                    restoreIcon = defaultIcon;
                }
                stageMapper.restoreStage(existing.getId(), restoreIcon.trim(), nextSortOrder);
            }
            return existing.getId();
        }
        Stage stage = new Stage();
        stage.setSubjectId(subjectId);
        stage.setName(stageName);
        stage.setIcon(defaultIcon);
        stage.setSortOrder(nextSortOrder);
        stage.setStatus(1);
        stageMapper.insert(stage);
        return stage.getId();
    }

    private String defaultStageIcon(Subject subject) {
        String subjectIcon = subject.getIcon() == null ? "" : subject.getIcon().trim();
        return "📁".equals(subjectIcon) ? "📌" : "📁";
    }

    private String previewKey(Long userId, String token) {
        return PREVIEW_KEY_PREFIX + userId + ":" + token;
    }

    private void recordLog(String action, String targetType, String targetName, String ip) {
        LoginUser currentUser = SecurityUtils.getCurrentUser();
        operationLogService.record(currentUser.userId(), currentUser.account(), action,
                targetType, targetName, ip);
    }
}
