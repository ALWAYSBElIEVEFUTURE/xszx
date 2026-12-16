package com.yunshu.zhixue.modules.interviewbank.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yunshu.zhixue.common.enums.InterviewQuestionSource;
import com.yunshu.zhixue.common.enums.InterviewQuestionStatus;
import com.yunshu.zhixue.common.exception.BizException;
import com.yunshu.zhixue.common.exception.ErrorCode;
import com.yunshu.zhixue.common.response.FileErrorItem;
import com.yunshu.zhixue.modules.interviewbank.dto.InterviewImportCache;
import com.yunshu.zhixue.modules.interviewbank.dto.InterviewImportCacheRow;
import com.yunshu.zhixue.modules.interviewbank.dto.InterviewImportConfirmResponse;
import com.yunshu.zhixue.modules.interviewbank.dto.InterviewImportPreviewResponse;
import com.yunshu.zhixue.modules.interviewbank.dto.InterviewImportPreviewRow;
import com.yunshu.zhixue.modules.interviewbank.dto.InterviewImportSubjectSummary;
import com.yunshu.zhixue.modules.interviewbank.dto.InterviewImportWarning;
import com.yunshu.zhixue.modules.interviewbank.entity.InterviewQuestion;
import com.yunshu.zhixue.modules.interviewbank.mapper.InterviewQuestionMapper;
import com.yunshu.zhixue.modules.subject.entity.Subject;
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
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 面试题库 Excel 导入 / 模板（A-I07、A-I08、A-I15）。
 */
@Service
public class InterviewBankImportService {

    private static final long MAX_FILE_SIZE = 5L * 1024 * 1024;
    private static final int MAX_IMPORT_ROWS = 500;
    private static final int MAX_PREVIEW_ITEMS = 200;
    private static final int MAX_CONTENT_LENGTH = 2000;
    private static final int MAX_TOPIC_LENGTH = 50;
    private static final int DEFAULT_DIFFICULTY = 2;
    private static final Duration PREVIEW_TTL = Duration.ofMinutes(30);
    private static final String PREVIEW_KEY_PREFIX = "interviewbank:import:preview:";

    private static final String[] TEMPLATE_HEADERS = {
            "所属学科", "题干", "难度", "主题", "标签", "参考答案"
    };

    private final InterviewQuestionMapper interviewQuestionMapper;
    private final SubjectMapper subjectMapper;
    private final StringRedisTemplate stringRedisTemplate;
    private final ObjectMapper objectMapper;
    private final OperationLogService operationLogService;

    public InterviewBankImportService(InterviewQuestionMapper interviewQuestionMapper,
                                      SubjectMapper subjectMapper,
                                      StringRedisTemplate stringRedisTemplate,
                                      ObjectMapper objectMapper,
                                      OperationLogService operationLogService) {
        this.interviewQuestionMapper = interviewQuestionMapper;
        this.subjectMapper = subjectMapper;
        this.stringRedisTemplate = stringRedisTemplate;
        this.objectMapper = objectMapper;
        this.operationLogService = operationLogService;
    }

    /**
     * A-I07 导入预览：解析并整份校验，任一行无效即整份拒绝（30005 + fileErrors）。
     */
    public InterviewImportPreviewResponse preview(MultipartFile file, Long userId) {
        validateFile(file);
        String fileName = file.getOriginalFilename() == null ? "" : file.getOriginalFilename();
        List<InterviewImportCacheRow> parsedRows = new ArrayList<>();
        List<InterviewImportPreviewRow> previewRows = new ArrayList<>();
        List<FileErrorItem> allErrors = new ArrayList<>();
        List<InterviewImportWarning> allWarnings = new ArrayList<>();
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
                    missing.add("所属学科");
                }
                if (!columns.containsKey("content")) {
                    missing.add("题干");
                }
                if (!missing.isEmpty()) {
                    throw new BizException(ErrorCode.PARAM_INVALID,
                            "缺少必需列：" + String.join("、", missing));
                }

                Map<String, Subject> subjectByName = new HashMap<>();
                for (Subject subject : subjectMapper.selectList(new LambdaQueryWrapper<Subject>()
                        .orderByAsc(Subject::getSortOrder).orderByAsc(Subject::getId))) {
                    if (subject.getName() != null) {
                        subjectByName.put(subject.getName().trim(), subject);
                    }
                }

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
                    InterviewImportCacheRow parsed = parseRow(rowNumber, values, subjectByName,
                            rowErrors, rowWarnings);
                    parsed.setSourceSeq(parsedRows.size() + 1);
                    if (!rowErrors.isEmpty()) {
                        allErrors.addAll(rowErrors);
                    }
                    if (!rowWarnings.isEmpty()) {
                        warningRowCount++;
                        allWarnings.add(new InterviewImportWarning(rowNumber,
                                String.join("；", rowWarnings)));
                    }
                    parsedRows.add(parsed);
                    String subjectName = values.getOrDefault("subject", "").trim();
                    previewRows.add(new InterviewImportPreviewRow(
                            rowNumber,
                            subjectName,
                            parsed.getContent(),
                            parsed.getTopic(),
                            parsed.getDifficulty(),
                            parsed.getTags()
                    ));
                }
            }
        } catch (BizException ex) {
            throw ex;
        } catch (IOException ex) {
            throw new BizException(ErrorCode.FILE_INVALID, "文件内容不是有效的 Excel 文件");
        }

        if (parsedRows.isEmpty()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "文件中没有可导入的数据行");
        }
        if (!allErrors.isEmpty()) {
            throw BizException.ofFileErrors("导入校验失败，请修正后重新上传", allErrors);
        }

        String previewToken = UUID.randomUUID().toString().replace("-", "");
        InterviewImportCache cache = new InterviewImportCache();
        cache.setFileName(fileName);
        cache.setRows(parsedRows);
        try {
            String json = objectMapper.writeValueAsString(cache);
            stringRedisTemplate.opsForValue().set(previewKey(userId, previewToken), json, PREVIEW_TTL);
        } catch (Exception ex) {
            throw new BizException(ErrorCode.INTERNAL_ERROR, "生成导入预览失败，请稍后重试");
        }

        List<InterviewImportSubjectSummary> summaries = collectSubjectSummary(parsedRows);
        List<InterviewImportWarning> warnings = allWarnings.size() > MAX_PREVIEW_ITEMS
                ? new ArrayList<>(allWarnings.subList(0, MAX_PREVIEW_ITEMS))
                : allWarnings;
        List<InterviewImportPreviewRow> rows = previewRows.size() > MAX_PREVIEW_ITEMS
                ? new ArrayList<>(previewRows.subList(0, MAX_PREVIEW_ITEMS))
                : previewRows;
        return new InterviewImportPreviewResponse(
                previewToken,
                fileName,
                file.getSize(),
                parsedRows.size(),
                summaries,
                warningRowCount,
                warnings,
                rows
        );
    }

    /**
     * A-I08 确认导入：按预览 token 单事务批量入库并消费 token。
     */
    @Transactional(rollbackFor = Exception.class)
    public InterviewImportConfirmResponse confirm(String previewToken, Long userId, String ip) {
        String token = previewToken == null ? "" : previewToken.trim();
        if (token.isEmpty()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "预览令牌不能为空");
        }
        String key = previewKey(userId, token);
        String json = stringRedisTemplate.opsForValue().get(key);
        if (json == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "导入预览已失效，请重新上传文件");
        }
        InterviewImportCache cache;
        try {
            cache = objectMapper.readValue(json, InterviewImportCache.class);
        } catch (Exception ex) {
            stringRedisTemplate.delete(key);
            throw new BizException(ErrorCode.NOT_FOUND, "导入预览已失效，请重新上传文件");
        }
        if (cache.getRows().isEmpty()) {
            stringRedisTemplate.delete(key);
            throw new BizException(ErrorCode.PARAM_INVALID, "导入预览中没有可导入的题目");
        }
        if (cache.getRows().size() > MAX_IMPORT_ROWS) {
            throw new BizException(ErrorCode.PARAM_INVALID, "单次最多导入 " + MAX_IMPORT_ROWS + " 道题目");
        }

        // 确认入库前复核学科仍然有效，避免预览后学科被删除
        Set<Long> subjectIds = new HashSet<>();
        for (InterviewImportCacheRow row : cache.getRows()) {
            if (row.getSubjectId() == null) {
                throw new BizException(ErrorCode.PARAM_INVALID, "导入预览缺少学科信息，请重新上传导入文件");
            }
            subjectIds.add(row.getSubjectId());
        }
        if (subjectMapper.selectBatchIds(subjectIds).size() != subjectIds.size()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "存在已被删除的学科，请重新上传导入文件");
        }

        String fileName = cache.getFileName() == null ? "" : cache.getFileName();
        String docName = fileName.length() > 255 ? fileName.substring(0, 255) : fileName;
        int totalCount = 0;
        for (InterviewImportCacheRow row : cache.getRows()) {
            InterviewQuestion question = new InterviewQuestion();
            question.setSubjectId(row.getSubjectId());
            question.setContent(row.getContent());
            question.setReferenceAnswer(row.getReferenceAnswer());
            question.setTopic(row.getTopic());
            question.setDifficulty(row.getDifficulty());
            question.setTags(row.getTags());
            question.setSourceType(InterviewQuestionSource.EXCEL_IMPORT.getCode());
            question.setSourceDocName(docName);
            question.setSourceSeq(row.getSourceSeq());
            question.setStatus(InterviewQuestionStatus.ONLINE.getCode());
            interviewQuestionMapper.insert(question);
            totalCount++;
        }

        stringRedisTemplate.delete(key);
        recordLog("新增", "面试题", "批量导入「" + fileName + "」：成功" + totalCount + "道", ip);
        return new InterviewImportConfirmResponse(totalCount);
    }

    /**
     * A-I15 下载导入模板（6 列表头 + 1 行示例）。
     */
    public byte[] generateTemplate() {
        try (XSSFWorkbook workbook = new XSSFWorkbook();
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = workbook.createSheet("面试题导入模板");
            Row headerRow = sheet.createRow(0);
            for (int i = 0; i < TEMPLATE_HEADERS.length; i++) {
                headerRow.createCell(i).setCellValue(TEMPLATE_HEADERS[i]);
                sheet.setColumnWidth(i, 24 * 256);
            }
            String[] example = {
                    "AI应用与智能体开发",
                    "Ollama 是什么，有什么作用？",
                    "中等",
                    "大模型与本地部署",
                    "Ollama,本地部署,Spring AI",
                    "Ollama 是一个轻量级的本地大模型部署工具，允许用户快速在本地或服务器上部署和管理多个大语言模型。\n"
                            + "核心作用：本地推理（避免依赖云端 API，降低延迟与成本）、模型管理（支持多模型运行与切换）、"
                            + "轻量化（优化模型加载速度，适合边缘设备）。"
            };
            Row exampleRow = sheet.createRow(1);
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
    // 解析与校验辅助
    // ============================

    private String previewKey(Long userId, String token) {
        return PREVIEW_KEY_PREFIX + userId + ":" + token;
    }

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
            case "所属学科", "方向" -> "subject";
            case "题干", "题目" -> "content";
            case "难度" -> "difficulty";
            case "主题", "知识点" -> "topic";
            case "标签" -> "tags";
            case "参考答案" -> "referenceAnswer";
            default -> null;
        };
    }

    private Map<String, String> readRowValues(Row row, Map<String, Integer> columns,
                                              DataFormatter formatter, FormulaEvaluator evaluator) {
        Map<String, String> values = new HashMap<>();
        String[] keys = {"subject", "content", "difficulty", "topic", "tags", "referenceAnswer"};
        for (String key : keys) {
            Integer column = columns.get(key);
            if (column == null) {
                values.put(key, "");
            } else if ("referenceAnswer".equals(key)) {
                // 参考答案保留原始换行与排版，仅用于判空时再处理
                values.put(key, cellRawText(row, column, formatter, evaluator));
            } else {
                values.put(key, cellText(row, column, formatter, evaluator));
            }
        }
        return values;
    }

    private boolean isBlankRow(Map<String, String> values) {
        for (String value : values.values()) {
            if (value != null && !value.trim().isEmpty()) {
                return false;
            }
        }
        return true;
    }

    private String cellText(Row row, int columnIndex, DataFormatter formatter,
                            FormulaEvaluator evaluator) {
        String value = cellRawText(row, columnIndex, formatter, evaluator);
        return value == null ? "" : value.trim();
    }

    private String cellRawText(Row row, int columnIndex, DataFormatter formatter,
                               FormulaEvaluator evaluator) {
        Cell cell = row.getCell(columnIndex);
        if (cell == null) {
            return "";
        }
        try {
            String value = formatter.formatCellValue(cell, evaluator);
            return value == null ? "" : value;
        } catch (Exception ex) {
            try {
                String value = formatter.formatCellValue(cell);
                return value == null ? "" : value;
            } catch (Exception inner) {
                return "";
            }
        }
    }

    private InterviewImportCacheRow parseRow(int rowNumber, Map<String, String> values,
                                             Map<String, Subject> subjectByName,
                                             List<FileErrorItem> errors,
                                             List<String> warnings) {
        InterviewImportCacheRow row = new InterviewImportCacheRow();

        String subjectName = values.getOrDefault("subject", "").trim();
        if (subjectName.isEmpty()) {
            errors.add(new FileErrorItem(rowNumber, "所属学科", "所属学科不能为空"));
        } else {
            Subject subject = subjectByName.get(subjectName);
            if (subject == null) {
                errors.add(new FileErrorItem(rowNumber, "所属学科",
                        "所属学科「" + subjectName + "」不存在或已删除"));
            } else {
                row.setSubjectId(subject.getId());
            }
        }

        String content = values.getOrDefault("content", "").trim();
        if (content.isEmpty()) {
            errors.add(new FileErrorItem(rowNumber, "题干", "题干不能为空"));
        } else if (content.length() > MAX_CONTENT_LENGTH) {
            errors.add(new FileErrorItem(rowNumber, "题干", "题干不能超过2000个字符"));
        }
        row.setContent(content);

        String difficultyRaw = values.getOrDefault("difficulty", "").trim();
        if (difficultyRaw.isEmpty()) {
            row.setDifficulty(DEFAULT_DIFFICULTY);
            warnings.add("难度留空，按「中等」入库");
        } else {
            Integer difficulty = parseDifficulty(difficultyRaw);
            if (difficulty == null) {
                errors.add(new FileErrorItem(rowNumber, "难度",
                        "难度只能为 简单/中等/困难 或 1/2/3"));
            }
            row.setDifficulty(difficulty);
        }

        String topic = values.getOrDefault("topic", "").trim();
        if (topic.isEmpty()) {
            row.setTopic(null);
        } else if (topic.length() > MAX_TOPIC_LENGTH) {
            errors.add(new FileErrorItem(rowNumber, "主题", "主题不能超过50个字符"));
            row.setTopic(null);
        } else {
            row.setTopic(topic);
        }

        List<String> tagErrors = new ArrayList<>();
        String tags = InterviewBankAdminService.normalizeTags(
                values.getOrDefault("tags", ""), "标签", tagErrors);
        if (!tagErrors.isEmpty()) {
            for (String tagError : tagErrors) {
                errors.add(new FileErrorItem(rowNumber, "标签", tagError));
            }
        }
        row.setTags(tags);

        String answerRaw = values.getOrDefault("referenceAnswer", "");
        String answer = answerRaw == null ? "" : answerRaw.trim();
        row.setReferenceAnswer(answer.isEmpty() ? null : answer);
        return row;
    }

    /** 难度容错：简单/易、中等/中、困难/难 或 1/2/3；无法识别返回 null */
    private Integer parseDifficulty(String raw) {
        if (raw == null) {
            return null;
        }
        return switch (raw.trim()) {
            case "简单", "易", "1" -> 1;
            case "中等", "中", "2" -> 2;
            case "困难", "难", "3" -> 3;
            default -> null;
        };
    }

    private List<InterviewImportSubjectSummary> collectSubjectSummary(
            List<InterviewImportCacheRow> rows) {
        Map<Long, Integer> counts = new LinkedHashMap<>();
        for (InterviewImportCacheRow row : rows) {
            if (row.getSubjectId() != null) {
                counts.merge(row.getSubjectId(), 1, Integer::sum);
            }
        }
        List<InterviewImportSubjectSummary> summary = new ArrayList<>();
        if (counts.isEmpty()) {
            return summary;
        }
        Map<Long, String> nameMap = new HashMap<>();
        for (Subject subject : subjectMapper.selectBatchIds(counts.keySet())) {
            nameMap.put(subject.getId(), subject.getName());
        }
        for (Map.Entry<Long, Integer> entry : counts.entrySet()) {
            summary.add(new InterviewImportSubjectSummary(entry.getKey(),
                    nameMap.get(entry.getKey()), entry.getValue()));
        }
        return summary;
    }

    private void recordLog(String action, String targetType, String targetName, String ip) {
        LoginUser currentUser = SecurityUtils.getCurrentUser();
        operationLogService.record(currentUser.userId(), currentUser.account(), action,
                targetType, targetName, ip);
    }
}
