package com.yunshu.zhixue.modules.system.controller.admin;

import com.yunshu.zhixue.common.response.ApiResponse;
import com.yunshu.zhixue.common.response.PageResult;
import com.yunshu.zhixue.modules.system.dto.OperationLogItem;
import com.yunshu.zhixue.modules.system.service.OperationLogAdminService;
import com.yunshu.zhixue.security.RequirePermission;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;

/**
 * 管理端操作日志接口（A-G01 ~ A-G04），需要 system:log_view 权限。
 */
@RestController
@RequestMapping("/api/admin/v1/logs")
@RequirePermission("system:log_view")
public class OperationLogController {

    private final OperationLogAdminService operationLogAdminService;

    public OperationLogController(OperationLogAdminService operationLogAdminService) {
        this.operationLogAdminService = operationLogAdminService;
    }

    /** A-G01 日志列表（分页 + 筛选） */
    @GetMapping
    public ApiResponse<PageResult<OperationLogItem>> list(
            @RequestParam(value = "keyword", required = false) String keyword,
            @RequestParam(value = "operationType", required = false) String operationType,
            @RequestParam(value = "startDate", required = false) String startDate,
            @RequestParam(value = "endDate", required = false) String endDate,
            @RequestParam(value = "page", defaultValue = "1") int page,
            @RequestParam(value = "pageSize", defaultValue = "10") int pageSize) {
        return ApiResponse.ok(operationLogAdminService.list(keyword, operationType, startDate, endDate,
                page, pageSize));
    }

    /** A-G02 日志详情 */
    @GetMapping("/{id:\\d+}")
    public ApiResponse<OperationLogItem> detail(@PathVariable("id") Long id) {
        return ApiResponse.ok(operationLogAdminService.detail(id));
    }

    /** A-G03 导出 CSV（带 BOM，文件名 RFC 5987 编码） */
    @GetMapping("/export")
    public ResponseEntity<byte[]> export(
            @RequestParam(value = "keyword", required = false) String keyword,
            @RequestParam(value = "operationType", required = false) String operationType,
            @RequestParam(value = "startDate", required = false) String startDate,
            @RequestParam(value = "endDate", required = false) String endDate,
            HttpServletRequest servletRequest) {
        byte[] content = operationLogAdminService.exportCsv(keyword, operationType, startDate, endDate,
                resolveClientIp(servletRequest));
        String fileName = operationLogAdminService.buildExportFileName();
        ContentDisposition disposition = ContentDisposition.attachment()
                .filename(fileName, StandardCharsets.UTF_8)
                .build();
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .body(content);
    }

    /** A-G04 清空日志（物理删除并写入一条留痕记录） */
    @DeleteMapping
    public ApiResponse<Void> clear(HttpServletRequest servletRequest) {
        operationLogAdminService.clearAll(resolveClientIp(servletRequest));
        return ApiResponse.ok();
    }

    private String resolveClientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        String realIp = request.getHeader("X-Real-IP");
        if (realIp != null && !realIp.isBlank()) {
            return realIp.trim();
        }
        return request.getRemoteAddr();
    }
}
