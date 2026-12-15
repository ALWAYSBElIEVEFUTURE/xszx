package com.yunshu.zhixue.modules.system.service;

import com.yunshu.zhixue.modules.system.entity.OperationLog;
import com.yunshu.zhixue.modules.system.mapper.OperationLogMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.ZoneOffset;

/**
 * 操作日志写入服务：日志失败只记录告警，不影响主流程。
 */
@Service
public class OperationLogService {

    private static final Logger log = LoggerFactory.getLogger(OperationLogService.class);
    private static final int MAX_IP_LENGTH = 64;

    private final OperationLogMapper operationLogMapper;

    public OperationLogService(OperationLogMapper operationLogMapper) {
        this.operationLogMapper = operationLogMapper;
    }

    public void record(Long userId, String username, String action, String targetType,
                       String targetName, String ip) {
        try {
            OperationLog entry = new OperationLog();
            entry.setUserId(userId);
            entry.setUsername(truncate(username, 50));
            entry.setAction(truncate(action, 50));
            entry.setTargetType(truncate(targetType, 50));
            entry.setTargetName(truncate(targetName, 255));
            entry.setIp(truncate(ip == null || ip.isBlank() ? "unknown" : ip, MAX_IP_LENGTH));
            entry.setCreatedAt(LocalDateTime.now(ZoneOffset.UTC));
            operationLogMapper.insert(entry);
        } catch (Exception ex) {
            log.warn("写入操作日志失败: action={}, targetType={}, targetName={}", action, targetType, targetName, ex);
        }
    }

    private String truncate(String value, int maxLength) {
        if (value == null) {
            return "";
        }
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }
}
