package com.yunshu.zhixue.modules.interviewbank.controller.admin;

import com.yunshu.zhixue.common.response.ApiResponse;
import com.yunshu.zhixue.common.response.PageResult;
import com.yunshu.zhixue.common.util.WebUtils;
import com.yunshu.zhixue.modules.interviewbank.dto.InterviewImportConfirmRequest;
import com.yunshu.zhixue.modules.interviewbank.dto.InterviewImportConfirmResponse;
import com.yunshu.zhixue.modules.interviewbank.dto.InterviewImportPreviewResponse;
import com.yunshu.zhixue.modules.interviewbank.dto.InterviewQuestionDetailResponse;
import com.yunshu.zhixue.modules.interviewbank.dto.InterviewQuestionListItem;
import com.yunshu.zhixue.modules.interviewbank.dto.SaveInterviewQuestionRequest;
import com.yunshu.zhixue.modules.interviewbank.service.InterviewBankAdminService;
import com.yunshu.zhixue.modules.interviewbank.service.InterviewBankImportService;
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
 * 管理端面试题库接口（A-I01 ~ A-I05、A-I07、A-I08、A-I15）。
 */
@RestController
@RequestMapping("/api/admin/v1/interview-questions")
public class InterviewBankController {

    private static final String TEMPLATE_FILE_NAME = "interview_question_import_template.xlsx";
    private static final MediaType XLSX_MEDIA_TYPE = MediaType.parseMediaType(
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

    private final InterviewBankAdminService interviewBankAdminService;
    private final InterviewBankImportService interviewBankImportService;

    public InterviewBankController(InterviewBankAdminService interviewBankAdminService,
                                   InterviewBankImportService interviewBankImportService) {
        this.interviewBankAdminService = interviewBankAdminService;
        this.interviewBankImportService = interviewBankImportService;
    }

    /** A-I01 面试题列表 */
    @GetMapping
    @RequirePermission("interviewbank:view")
    public ApiResponse<PageResult<InterviewQuestionListItem>> list(
            @RequestParam(value = "keyword", required = false) String keyword,
            @RequestParam(value = "subjectId", required = false) Long subjectId,
            @RequestParam(value = "topic", required = false) String topic,
            @RequestParam(value = "difficulty", required = false) Integer difficulty,
            @RequestParam(value = "unclassified", required = false, defaultValue = "false")
            Boolean unclassified,
            @RequestParam(value = "page", defaultValue = "1") int page,
            @RequestParam(value = "pageSize", defaultValue = "10") int pageSize) {
        return ApiResponse.ok(interviewBankAdminService.list(keyword, subjectId, topic,
                difficulty, unclassified, page, pageSize));
    }

    /** A-I07 导入预览 */
    @PostMapping("/import/preview")
    @RequirePermission("interviewbank:edit")
    public ApiResponse<InterviewImportPreviewResponse> preview(
            @RequestParam(value = "file", required = false) MultipartFile file) {
        LoginUser currentUser = SecurityUtils.getCurrentUser();
        return ApiResponse.ok(interviewBankImportService.preview(file, currentUser.userId()));
    }

    /** A-I08 导入确认 */
    @PostMapping("/import/confirm")
    @RequirePermission("interviewbank:edit")
    public ApiResponse<InterviewImportConfirmResponse> confirm(
            @Valid @RequestBody InterviewImportConfirmRequest request,
            HttpServletRequest servletRequest) {
        LoginUser currentUser = SecurityUtils.getCurrentUser();
        return ApiResponse.ok(interviewBankImportService.confirm(request.getPreviewToken(),
                currentUser.userId(), WebUtils.getClientIp(servletRequest)));
    }

    /** A-I15 下载导入模板 */
    @GetMapping("/import/template")
    @RequirePermission("interviewbank:edit")
    public ResponseEntity<byte[]> template() {
        byte[] content = interviewBankImportService.generateTemplate();
        ContentDisposition disposition = ContentDisposition.attachment()
                .filename(TEMPLATE_FILE_NAME, StandardCharsets.UTF_8)
                .build();
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .contentType(XLSX_MEDIA_TYPE)
                .body(content);
    }

    /** A-I03 手工录入题目 */
    @PostMapping
    @RequirePermission("interviewbank:edit")
    public ApiResponse<Void> create(@Valid @RequestBody SaveInterviewQuestionRequest request,
                                    HttpServletRequest servletRequest) {
        interviewBankAdminService.create(request, WebUtils.getClientIp(servletRequest));
        return ApiResponse.ok();
    }

    /** A-I02 面试题详情 */
    @GetMapping("/{id:\\d+}")
    @RequirePermission("interviewbank:view")
    public ApiResponse<InterviewQuestionDetailResponse> detail(@PathVariable("id") Long id) {
        return ApiResponse.ok(interviewBankAdminService.detail(id));
    }

    /** A-I04 编辑题目 */
    @PutMapping("/{id:\\d+}")
    @RequirePermission("interviewbank:edit")
    public ApiResponse<Void> update(@PathVariable("id") Long id,
                                    @Valid @RequestBody SaveInterviewQuestionRequest request,
                                    HttpServletRequest servletRequest) {
        interviewBankAdminService.update(id, request, WebUtils.getClientIp(servletRequest));
        return ApiResponse.ok();
    }

    /** A-I05 删除题目 */
    @DeleteMapping("/{id:\\d+}")
    @RequirePermission("interviewbank:delete")
    public ApiResponse<Void> delete(@PathVariable("id") Long id,
                                    HttpServletRequest servletRequest) {
        interviewBankAdminService.delete(id, WebUtils.getClientIp(servletRequest));
        return ApiResponse.ok();
    }
}
