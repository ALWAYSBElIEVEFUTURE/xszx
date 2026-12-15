package com.yunshu.zhixue.modules.course.controller.admin;

import com.yunshu.zhixue.common.response.ApiResponse;
import com.yunshu.zhixue.common.response.PageResult;
import com.yunshu.zhixue.common.util.WebUtils;
import com.yunshu.zhixue.modules.course.dto.CourseImportConfirmRequest;
import com.yunshu.zhixue.modules.course.dto.CourseImportConfirmResponse;
import com.yunshu.zhixue.modules.course.dto.CourseImportPreviewResponse;
import com.yunshu.zhixue.modules.course.dto.CourseListItem;
import com.yunshu.zhixue.modules.course.dto.CourseStatsResponse;
import com.yunshu.zhixue.modules.course.dto.SaveCourseRequest;
import com.yunshu.zhixue.modules.course.service.CourseAdminService;
import com.yunshu.zhixue.modules.course.service.CourseImportService;
import com.yunshu.zhixue.security.LoginUser;
import com.yunshu.zhixue.security.RequirePermission;
import com.yunshu.zhixue.security.SecurityUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;

/**
 * 管理端 B站课程库接口（A-C01 ~ A-C08）。
 */
@RestController
@RequestMapping("/api/admin/v1/courses")
public class CourseController {

    private static final String TEMPLATE_FILE_NAME = "course_import_template.xlsx";
    private static final MediaType XLSX_MEDIA_TYPE = MediaType.parseMediaType(
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

    private final CourseAdminService courseAdminService;
    private final CourseImportService courseImportService;

    public CourseController(CourseAdminService courseAdminService,
                            CourseImportService courseImportService) {
        this.courseAdminService = courseAdminService;
        this.courseImportService = courseImportService;
    }

    /** A-C01 统计卡 + 学科字典 */
    @GetMapping("/stats")
    @RequirePermission("course:view")
    public ApiResponse<CourseStatsResponse> stats() {
        return ApiResponse.ok(courseAdminService.stats());
    }

    /** A-C02 课程列表 */
    @GetMapping
    @RequirePermission("course:view")
    public ApiResponse<PageResult<CourseListItem>> list(
            @RequestParam(value = "keyword", required = false) String keyword,
            @RequestParam(value = "subjectId", required = false) Long subjectId,
            @RequestParam(value = "source", required = false) Integer source,
            @RequestParam(value = "page", defaultValue = "1") int page,
            @RequestParam(value = "pageSize", defaultValue = "10") int pageSize) {
        return ApiResponse.ok(courseAdminService.list(keyword, subjectId, source, page, pageSize));
    }

    /** A-C03 新增课程 */
    @PostMapping
    @RequirePermission("course:add")
    public ApiResponse<Void> create(@Valid @RequestBody SaveCourseRequest request,
                                    HttpServletRequest servletRequest) {
        courseAdminService.create(request, WebUtils.getClientIp(servletRequest));
        return ApiResponse.ok();
    }

    /** A-C04 编辑课程 */
    @PutMapping("/{id:\\d+}")
    @RequirePermission("course:edit")
    public ApiResponse<Void> update(@PathVariable("id") Long id,
                                    @Valid @RequestBody SaveCourseRequest request,
                                    HttpServletRequest servletRequest) {
        courseAdminService.update(id, request, WebUtils.getClientIp(servletRequest));
        return ApiResponse.ok();
    }

    /** A-C05 删除课程 */
    @DeleteMapping("/{id:\\d+}")
    @RequirePermission("course:delete")
    public ApiResponse<Void> delete(@PathVariable("id") Long id,
                                    HttpServletRequest servletRequest) {
        courseAdminService.delete(id, WebUtils.getClientIp(servletRequest));
        return ApiResponse.ok();
    }

    /** A-C06 批量导入预览 */
    @PostMapping("/import/preview")
    @RequirePermission("course:add")
    public ApiResponse<CourseImportPreviewResponse> preview(
            @RequestParam(value = "file", required = false) MultipartFile file) {
        LoginUser currentUser = SecurityUtils.getCurrentUser();
        return ApiResponse.ok(courseImportService.preview(file, currentUser.userId()));
    }

    /** A-C07 批量导入确认 */
    @PostMapping("/import/confirm")
    @RequirePermission("course:add")
    public ApiResponse<CourseImportConfirmResponse> confirm(
            @Valid @RequestBody CourseImportConfirmRequest request,
            HttpServletRequest servletRequest) {
        LoginUser currentUser = SecurityUtils.getCurrentUser();
        return ApiResponse.ok(courseImportService.confirm(request.getPreviewToken(),
                currentUser.userId(), WebUtils.getClientIp(servletRequest)));
    }

    /** A-C08 下载导入模板 */
    @GetMapping("/import/template")
    @RequirePermission("course:add")
    public ResponseEntity<byte[]> template() {
        byte[] content = courseImportService.generateTemplate();
        ContentDisposition disposition = ContentDisposition.attachment()
                .filename(TEMPLATE_FILE_NAME, StandardCharsets.UTF_8)
                .build();
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .contentType(XLSX_MEDIA_TYPE)
                .body(content);
    }
}
