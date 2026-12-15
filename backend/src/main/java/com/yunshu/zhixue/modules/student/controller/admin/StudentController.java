package com.yunshu.zhixue.modules.student.controller.admin;

import com.yunshu.zhixue.common.response.ApiResponse;
import com.yunshu.zhixue.common.response.PageResult;
import com.yunshu.zhixue.common.util.WebUtils;
import com.yunshu.zhixue.modules.student.dto.StudentBatchIdsRequest;
import com.yunshu.zhixue.modules.student.dto.StudentBatchStatusRequest;
import com.yunshu.zhixue.modules.student.dto.StudentDetailResponse;
import com.yunshu.zhixue.modules.student.dto.StudentExportFile;
import com.yunshu.zhixue.modules.student.dto.StudentInterviewItem;
import com.yunshu.zhixue.modules.student.dto.StudentListItem;
import com.yunshu.zhixue.modules.student.dto.StudentStatusRequest;
import com.yunshu.zhixue.modules.student.service.StudentAdminService;
import com.yunshu.zhixue.security.RequirePermission;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;

/**
 * 管理端学员管理接口（A-U01 ~ A-U08）。
 */
@RestController
@RequestMapping("/api/admin/v1/students")
public class StudentController {

    private static final MediaType XLSX_MEDIA_TYPE = MediaType.parseMediaType(
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

    private final StudentAdminService studentAdminService;

    public StudentController(StudentAdminService studentAdminService) {
        this.studentAdminService = studentAdminService;
    }

    /** A-U01 学员列表 */
    @GetMapping
    @RequirePermission("student:view")
    public ApiResponse<PageResult<StudentListItem>> list(
            @RequestParam(value = "keyword", required = false) String keyword,
            @RequestParam(value = "status", required = false) Integer status,
            @RequestParam(value = "page", defaultValue = "1") int page,
            @RequestParam(value = "pageSize", defaultValue = "10") int pageSize) {
        return ApiResponse.ok(studentAdminService.list(keyword, status, page, pageSize));
    }

    /** A-U08 导出学员列表 Excel */
    @GetMapping("/export")
    @RequirePermission("student:view")
    public ResponseEntity<byte[]> export(
            @RequestParam(value = "keyword", required = false) String keyword,
            @RequestParam(value = "status", required = false) Integer status,
            HttpServletRequest servletRequest) {
        StudentExportFile file = studentAdminService.export(keyword, status,
                WebUtils.getClientIp(servletRequest));
        ContentDisposition disposition = ContentDisposition.attachment()
                .filename(file.fileName(), StandardCharsets.UTF_8)
                .build();
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .contentType(XLSX_MEDIA_TYPE)
                .body(file.content());
    }

    /** A-U03 批量启用 / 禁用 */
    @PutMapping("/batch-status")
    @RequirePermission("student:edit")
    public ApiResponse<Void> batchStatus(@Valid @RequestBody StudentBatchStatusRequest request,
                                         HttpServletRequest servletRequest) {
        studentAdminService.batchStatus(request, WebUtils.getClientIp(servletRequest));
        return ApiResponse.ok();
    }

    /** A-U05 批量删除 */
    @DeleteMapping("/batch")
    @RequirePermission("student:delete")
    public ApiResponse<Void> batchDelete(@Valid @RequestBody StudentBatchIdsRequest request,
                                         HttpServletRequest servletRequest) {
        studentAdminService.batchDelete(request, WebUtils.getClientIp(servletRequest));
        return ApiResponse.ok();
    }

    /** A-U02 启用 / 禁用单个学员 */
    @PutMapping("/{id:\\d+}/status")
    @RequirePermission("student:edit")
    public ApiResponse<Void> updateStatus(@PathVariable("id") Long id,
                                          @Valid @RequestBody StudentStatusRequest request,
                                          HttpServletRequest servletRequest) {
        studentAdminService.updateStatus(id, request, WebUtils.getClientIp(servletRequest));
        return ApiResponse.ok();
    }

    /** A-U04 删除学员 */
    @DeleteMapping("/{id:\\d+}")
    @RequirePermission("student:delete")
    public ApiResponse<Void> delete(@PathVariable("id") Long id,
                                    HttpServletRequest servletRequest) {
        studentAdminService.delete(id, WebUtils.getClientIp(servletRequest));
        return ApiResponse.ok();
    }

    /** A-U06 学员详情 + 学习统计 */
    @GetMapping("/{id:\\d+}/detail")
    @RequirePermission("student:view")
    public ApiResponse<StudentDetailResponse> detail(@PathVariable("id") Long id) {
        return ApiResponse.ok(studentAdminService.detail(id));
    }

    /** A-U07 学员 AI 面试记录（分页） */
    @GetMapping("/{id:\\d+}/interviews")
    @RequirePermission("student:view")
    public ApiResponse<PageResult<StudentInterviewItem>> interviews(
            @PathVariable("id") Long id,
            @RequestParam(value = "page", defaultValue = "1") int page,
            @RequestParam(value = "pageSize", defaultValue = "5") int pageSize) {
        return ApiResponse.ok(studentAdminService.interviews(id, page, pageSize));
    }
}
