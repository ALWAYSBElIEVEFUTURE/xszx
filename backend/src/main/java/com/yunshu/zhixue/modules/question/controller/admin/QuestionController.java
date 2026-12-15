package com.yunshu.zhixue.modules.question.controller.admin;

import com.yunshu.zhixue.common.response.ApiResponse;
import com.yunshu.zhixue.common.response.PageResult;
import com.yunshu.zhixue.common.util.WebUtils;
import com.yunshu.zhixue.modules.question.dto.QuestionAuditRequest;
import com.yunshu.zhixue.modules.question.dto.QuestionBatchIdsRequest;
import com.yunshu.zhixue.modules.question.dto.QuestionBatchStatusRequest;
import com.yunshu.zhixue.modules.question.dto.QuestionDetailResponse;
import com.yunshu.zhixue.modules.question.dto.QuestionExportFile;
import com.yunshu.zhixue.modules.question.dto.QuestionImportConfirmRequest;
import com.yunshu.zhixue.modules.question.dto.QuestionImportConfirmResponse;
import com.yunshu.zhixue.modules.question.dto.QuestionImportPreviewResponse;
import com.yunshu.zhixue.modules.question.dto.QuestionListItem;
import com.yunshu.zhixue.modules.question.dto.QuestionStatsResponse;
import com.yunshu.zhixue.modules.question.dto.QuestionStatusRequest;
import com.yunshu.zhixue.modules.question.dto.SaveQuestionRequest;
import com.yunshu.zhixue.modules.question.service.QuestionAdminService;
import com.yunshu.zhixue.modules.question.service.QuestionImportService;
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
 * 管理端题库管理接口（A-Q01 ~ A-Q15）。
 */
@RestController
@RequestMapping("/api/admin/v1/questions")
public class QuestionController {

    private static final String TEMPLATE_FILE_NAME = "question_import_template.xlsx";
    private static final MediaType XLSX_MEDIA_TYPE = MediaType.parseMediaType(
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

    private final QuestionAdminService questionAdminService;
    private final QuestionImportService questionImportService;

    public QuestionController(QuestionAdminService questionAdminService,
                              QuestionImportService questionImportService) {
        this.questionAdminService = questionAdminService;
        this.questionImportService = questionImportService;
    }

    /** A-Q01 统计卡 + 阶段字典 */
    @GetMapping("/stats")
    @RequirePermission("question:view")
    public ApiResponse<QuestionStatsResponse> stats() {
        return ApiResponse.ok(questionAdminService.stats());
    }

    /** A-Q02 题目列表 */
    @GetMapping
    @RequirePermission("question:view")
    public ApiResponse<PageResult<QuestionListItem>> list(
            @RequestParam(value = "keyword", required = false) String keyword,
            @RequestParam(value = "subjectId", required = false) Long subjectId,
            @RequestParam(value = "stageId", required = false) Long stageId,
            @RequestParam(value = "type", required = false) Integer type,
            @RequestParam(value = "difficulty", required = false) Integer difficulty,
            @RequestParam(value = "status", required = false) Integer status,
            @RequestParam(value = "page", defaultValue = "1") int page,
            @RequestParam(value = "pageSize", defaultValue = "10") int pageSize) {
        return ApiResponse.ok(questionAdminService.list(keyword, subjectId, stageId, type,
                difficulty, status, page, pageSize));
    }

    /** A-Q12 批量导入预览 */
    @PostMapping("/import/preview")
    @RequirePermission("question:import")
    public ApiResponse<QuestionImportPreviewResponse> preview(
            @RequestParam(value = "file", required = false) MultipartFile file) {
        LoginUser currentUser = SecurityUtils.getCurrentUser();
        return ApiResponse.ok(questionImportService.preview(file, currentUser.userId()));
    }

    /** A-Q13 批量导入确认 */
    @PostMapping("/import/confirm")
    @RequirePermission("question:import")
    public ApiResponse<QuestionImportConfirmResponse> confirm(
            @Valid @RequestBody QuestionImportConfirmRequest request,
            HttpServletRequest servletRequest) {
        LoginUser currentUser = SecurityUtils.getCurrentUser();
        return ApiResponse.ok(questionImportService.confirm(request.getPreviewToken(),
                currentUser.userId(), WebUtils.getClientIp(servletRequest)));
    }

    /** A-Q14 下载导入模板 */
    @GetMapping("/import/template")
    @RequirePermission("question:import")
    public ResponseEntity<byte[]> template() {
        byte[] content = questionImportService.generateTemplate();
        ContentDisposition disposition = ContentDisposition.attachment()
                .filename(TEMPLATE_FILE_NAME, StandardCharsets.UTF_8)
                .build();
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .contentType(XLSX_MEDIA_TYPE)
                .body(content);
    }

    /** A-Q15 按当前筛选导出 Excel */
    @GetMapping("/export")
    @RequirePermission("question:export")
    public ResponseEntity<byte[]> export(
            @RequestParam(value = "keyword", required = false) String keyword,
            @RequestParam(value = "subjectId", required = false) Long subjectId,
            @RequestParam(value = "stageId", required = false) Long stageId,
            @RequestParam(value = "type", required = false) Integer type,
            @RequestParam(value = "difficulty", required = false) Integer difficulty,
            @RequestParam(value = "status", required = false) Integer status,
            HttpServletRequest servletRequest) {
        QuestionExportFile exportFile = questionImportService.exportExcel(keyword, subjectId, stageId,
                type, difficulty, status, WebUtils.getClientIp(servletRequest));
        ContentDisposition disposition = ContentDisposition.attachment()
                .filename(exportFile.fileName(), StandardCharsets.UTF_8)
                .build();
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .contentType(XLSX_MEDIA_TYPE)
                .body(exportFile.content());
    }

    /** A-Q04 新增题目 */
    @PostMapping
    @RequirePermission("question:add")
    public ApiResponse<Void> create(@Valid @RequestBody SaveQuestionRequest request,
                                    HttpServletRequest servletRequest) {
        questionAdminService.create(request, WebUtils.getClientIp(servletRequest));
        return ApiResponse.ok();
    }

    /** A-Q10 批量上架 / 下架 */
    @PostMapping("/batch-status")
    @RequirePermission("question:edit")
    public ApiResponse<Void> batchStatus(@Valid @RequestBody QuestionBatchStatusRequest request,
                                         HttpServletRequest servletRequest) {
        questionAdminService.batchStatus(request, WebUtils.getClientIp(servletRequest));
        return ApiResponse.ok();
    }

    /** A-Q11 批量删除 */
    @PostMapping("/batch-delete")
    @RequirePermission("question:delete")
    public ApiResponse<Void> batchDelete(@Valid @RequestBody QuestionBatchIdsRequest request,
                                         HttpServletRequest servletRequest) {
        questionAdminService.batchDelete(request, WebUtils.getClientIp(servletRequest));
        return ApiResponse.ok();
    }

    /** A-Q03 题目详情 */
    @GetMapping("/{id:\\d+}")
    @RequirePermission("question:view")
    public ApiResponse<QuestionDetailResponse> detail(@PathVariable("id") Long id) {
        return ApiResponse.ok(questionAdminService.detail(id));
    }

    /** A-Q05 编辑题目 */
    @PutMapping("/{id:\\d+}")
    @RequirePermission("question:edit")
    public ApiResponse<Void> update(@PathVariable("id") Long id,
                                    @Valid @RequestBody SaveQuestionRequest request,
                                    HttpServletRequest servletRequest) {
        questionAdminService.update(id, request, WebUtils.getClientIp(servletRequest));
        return ApiResponse.ok();
    }

    /** A-Q06 删除题目 */
    @DeleteMapping("/{id:\\d+}")
    @RequirePermission("question:delete")
    public ApiResponse<Void> delete(@PathVariable("id") Long id,
                                    HttpServletRequest servletRequest) {
        questionAdminService.delete(id, WebUtils.getClientIp(servletRequest));
        return ApiResponse.ok();
    }

    /** A-Q07 审核 */
    @PostMapping("/{id:\\d+}/audit")
    @RequirePermission("question:audit")
    public ApiResponse<Void> audit(@PathVariable("id") Long id,
                                   @Valid @RequestBody QuestionAuditRequest request,
                                   HttpServletRequest servletRequest) {
        questionAdminService.audit(id, request, WebUtils.getClientIp(servletRequest));
        return ApiResponse.ok();
    }

    /** A-Q08 上架 / 下架 */
    @PostMapping("/{id:\\d+}/status")
    @RequirePermission("question:edit")
    public ApiResponse<Void> changeStatus(@PathVariable("id") Long id,
                                          @Valid @RequestBody QuestionStatusRequest request,
                                          HttpServletRequest servletRequest) {
        questionAdminService.changeStatus(id, request, WebUtils.getClientIp(servletRequest));
        return ApiResponse.ok();
    }

    /** A-Q09 重新提交审核 */
    @PostMapping("/{id:\\d+}/resubmit")
    @RequirePermission("question:edit")
    public ApiResponse<Void> resubmit(@PathVariable("id") Long id,
                                      HttpServletRequest servletRequest) {
        questionAdminService.resubmit(id, WebUtils.getClientIp(servletRequest));
        return ApiResponse.ok();
    }
}
