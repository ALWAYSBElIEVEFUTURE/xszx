package com.yunshu.zhixue.modules.system.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.yunshu.zhixue.common.exception.BizException;
import com.yunshu.zhixue.common.exception.ErrorCode;
import com.yunshu.zhixue.common.response.PageResult;
import com.yunshu.zhixue.modules.system.dto.OperationLogItem;
import com.yunshu.zhixue.modules.system.entity.OperationLog;
import com.yunshu.zhixue.modules.system.mapper.OperationLogMapper;
import com.yunshu.zhixue.security.LoginUser;
import com.yunshu.zhixue.security.SecurityUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;

/**
 * 管理端操作日志业务（A-G01 ~ A-G04）：查询、详情、导出 CSV、清空并留痕。
 */
@Service
public class OperationLogAdminService {

    private static final ZoneId SHANGHAI = ZoneId.of("Asia/Shanghai");
    private static final DateTimeFormatter DISPLAY_TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final DateTimeFormatter FILE_TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    /** operationType 筛选标签（原型下拉 value）→ operation_log.action 取值集合（附录 C） */
    private static final Map<String, List<String>> OPERATION_TYPE_ACTIONS = Map.of(
            "登录", List.of("登录"),
            "新增|创建|上传", List.of("新增", "创建", "上传"),
            "修改|更新|编辑", List.of("修改", "更新", "编辑"),
            "删除", List.of("删除"),
            "禁用|启用", List.of("禁用启用", "禁用", "启用"),
            "其他", List.of("登出", "导出", "其他")
    );

    private final OperationLogMapper operationLogMapper;
    private final OperationLogService operationLogService;

    public OperationLogAdminService(OperationLogMapper operationLogMapper,
                                    OperationLogService operationLogService) {
        this.operationLogMapper = operationLogMapper;
        this.operationLogService = operationLogService;
    }

    /**
     * A-G01 操作日志列表（分页）。
     */
    public PageResult<OperationLogItem> list(String keyword, String operationType,
                                             String startDate, String endDate,
                                             int page, int pageSize) {
        if (page < 1 || pageSize < 1 || pageSize > 100) {
            throw new BizException(ErrorCode.PARAM_INVALID, "分页参数不合法");
        }
        LambdaQueryWrapper<OperationLog> wrapper = buildQueryWrapper(keyword, operationType, startDate, endDate);
        Page<OperationLog> pageResult = operationLogMapper.selectPage(new Page<>(page, pageSize), wrapper);
        List<OperationLogItem> list = pageResult.getRecords().stream().map(this::toItem).toList();
        return PageResult.of(list, pageResult.getTotal(), page, pageSize);
    }

    /**
     * A-G02 操作日志详情。
     */
    public OperationLogItem detail(Long id) {
        OperationLog log = operationLogMapper.selectById(id);
        if (log == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "日志不存在");
        }
        return toItem(log);
    }

    /**
     * A-G03 导出 CSV（带 BOM），并把导出动作写入操作日志。
     */
    public byte[] exportCsv(String keyword, String operationType, String startDate, String endDate, String ip) {
        LambdaQueryWrapper<OperationLog> wrapper = buildQueryWrapper(keyword, operationType, startDate, endDate);
        List<OperationLog> logs = operationLogMapper.selectList(wrapper);

        StringBuilder csv = new StringBuilder();
        csv.append('﻿');
        csv.append("日志ID,操作人,操作类型,对象类型,对象描述,IP地址,操作时间\r\n");
        for (OperationLog log : logs) {
            csv.append(csvEscape(String.valueOf(log.getId()))).append(',')
                    .append(csvEscape(log.getUsername())).append(',')
                    .append(csvEscape(log.getAction())).append(',')
                    .append(csvEscape(log.getTargetType())).append(',')
                    .append(csvEscape(log.getTargetName())).append(',')
                    .append(csvEscape(log.getIp())).append(',')
                    .append(csvEscape(formatShanghaiTime(log.getCreatedAt()))).append("\r\n");
        }

        LoginUser currentUser = SecurityUtils.getCurrentUser();
        operationLogService.record(currentUser.userId(), currentUser.account(), "导出",
                "操作日志", "操作日志导出", ip);
        return csv.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
    }

    public String buildExportFileName() {
        return "操作日志_" + LocalDateTime.now(SHANGHAI).format(FILE_TIME_FORMATTER) + ".csv";
    }

    /**
     * A-G04 清空日志：物理删除全部日志，再写入一条留痕记录（同一事务，清空后列表恰余 1 条）。
     */
    @Transactional(rollbackFor = Exception.class)
    public void clearAll(String ip) {
        operationLogMapper.deleteAll();
        LoginUser currentUser = SecurityUtils.getCurrentUser();
        OperationLog audit = new OperationLog();
        audit.setUserId(currentUser.userId());
        audit.setUsername(currentUser.account());
        audit.setAction("删除");
        audit.setTargetType("操作日志");
        audit.setTargetName("全部日志");
        audit.setIp(ip);
        audit.setCreatedAt(LocalDateTime.now(ZoneOffset.UTC));
        operationLogMapper.insert(audit);
    }

    private LambdaQueryWrapper<OperationLog> buildQueryWrapper(String keyword, String operationType,
                                                               String startDate, String endDate) {
        LambdaQueryWrapper<OperationLog> wrapper = new LambdaQueryWrapper<>();

        if (keyword != null && !keyword.isBlank()) {
            String kw = keyword.trim();
            wrapper.and(w -> w.like(OperationLog::getUsername, kw)
                    .or().like(OperationLog::getAction, kw)
                    .or().like(OperationLog::getTargetType, kw)
                    .or().like(OperationLog::getTargetName, kw));
        }

        if (operationType != null && !operationType.isBlank() && !"全部".equals(operationType.trim())) {
            List<String> actions = OPERATION_TYPE_ACTIONS.get(operationType.trim());
            if (actions == null) {
                throw new BizException(ErrorCode.PARAM_INVALID, "operationType 不合法");
            }
            wrapper.in(OperationLog::getAction, actions);
        }

        LocalDate start = parseDate(startDate, "开始日期格式不正确");
        LocalDate end = parseDate(endDate, "结束日期格式不正确");
        if (start != null && end != null && start.isAfter(end)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "开始日期不能晚于结束日期");
        }
        if (start != null) {
            wrapper.ge(OperationLog::getCreatedAt, toUtcStart(start));
        }
        if (end != null) {
            wrapper.lt(OperationLog::getCreatedAt, toUtcStart(end.plusDays(1)));
        }

        wrapper.orderByDesc(OperationLog::getCreatedAt).orderByDesc(OperationLog::getId);
        return wrapper;
    }

    private LocalDate parseDate(String value, String errorMessage) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(value.trim());
        } catch (DateTimeParseException ex) {
            throw new BizException(ErrorCode.PARAM_INVALID, errorMessage);
        }
    }

    private LocalDateTime toUtcStart(LocalDate shanghaiDate) {
        return shanghaiDate.atStartOfDay(SHANGHAI)
                .withZoneSameInstant(ZoneOffset.UTC)
                .toLocalDateTime();
    }

    private String formatShanghaiTime(LocalDateTime utcTime) {
        if (utcTime == null) {
            return "";
        }
        return utcTime.atOffset(ZoneOffset.UTC)
                .atZoneSameInstant(SHANGHAI)
                .format(DISPLAY_TIME_FORMATTER);
    }

    private String csvEscape(String value) {
        if (value == null) {
            return "";
        }
        if (value.contains(",") || value.contains("\"") || value.contains("\n") || value.contains("\r")) {
            return "\"" + value.replace("\"", "\"\"") + "\"";
        }
        return value;
    }

    private OperationLogItem toItem(OperationLog log) {
        return new OperationLogItem(log.getId(), log.getUserId(), log.getUsername(), log.getAction(),
                log.getTargetType(), log.getTargetName(), log.getIp(), log.getCreatedAt());
    }
}
