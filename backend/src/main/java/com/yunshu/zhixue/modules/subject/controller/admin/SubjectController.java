package com.yunshu.zhixue.modules.subject.controller.admin;

import com.yunshu.zhixue.common.response.ApiResponse;
import com.yunshu.zhixue.common.util.WebUtils;
import com.yunshu.zhixue.modules.subject.dto.SaveStageRequest;
import com.yunshu.zhixue.modules.subject.dto.SaveSubjectRequest;
import com.yunshu.zhixue.modules.subject.dto.SortRequest;
import com.yunshu.zhixue.modules.subject.dto.StageStatusRequest;
import com.yunshu.zhixue.modules.subject.dto.SubjectCardItem;
import com.yunshu.zhixue.modules.subject.dto.SubjectStatsResponse;
import com.yunshu.zhixue.modules.subject.service.SubjectAdminService;
import com.yunshu.zhixue.security.RequirePermission;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 管理端学科管理接口（A-S01 ~ A-S11；阶段管理随学科权限点）。
 */
@RestController
@RequestMapping("/api/admin/v1/subjects")
public class SubjectController {

    private final SubjectAdminService subjectAdminService;

    public SubjectController(SubjectAdminService subjectAdminService) {
        this.subjectAdminService = subjectAdminService;
    }

    /** A-S01 学科管理统计卡 */
    @GetMapping("/stats")
    @RequirePermission("subject:view")
    public ApiResponse<SubjectStatsResponse> stats() {
        return ApiResponse.ok(subjectAdminService.stats());
    }

    /** A-S02 学科卡片列表（含全部未删除阶段） */
    @GetMapping
    @RequirePermission("subject:view")
    public ApiResponse<List<SubjectCardItem>> list() {
        return ApiResponse.ok(subjectAdminService.listSubjects());
    }

    /** A-S03 新增学科 */
    @PostMapping
    @RequirePermission("subject:add")
    public ApiResponse<Void> createSubject(@Valid @RequestBody SaveSubjectRequest request,
                                           HttpServletRequest servletRequest) {
        subjectAdminService.createSubject(request, WebUtils.getClientIp(servletRequest));
        return ApiResponse.ok();
    }

    /** A-S04 编辑学科 */
    @PutMapping("/{id:\\d+}")
    @RequirePermission("subject:edit")
    public ApiResponse<Void> updateSubject(@PathVariable("id") Long id,
                                           @Valid @RequestBody SaveSubjectRequest request,
                                           HttpServletRequest servletRequest) {
        subjectAdminService.updateSubject(id, request, WebUtils.getClientIp(servletRequest));
        return ApiResponse.ok();
    }

    /** A-S05 学科上移 / 下移 */
    @PutMapping("/sort")
    @RequirePermission("subject:edit")
    public ApiResponse<Void> sortSubject(@Valid @RequestBody SortRequest request,
                                         HttpServletRequest servletRequest) {
        subjectAdminService.sortSubject(request, WebUtils.getClientIp(servletRequest));
        return ApiResponse.ok();
    }

    /** A-S06 删除学科 */
    @DeleteMapping("/{id:\\d+}")
    @RequirePermission("subject:delete")
    public ApiResponse<Void> deleteSubject(@PathVariable("id") Long id,
                                           HttpServletRequest servletRequest) {
        subjectAdminService.deleteSubject(id, WebUtils.getClientIp(servletRequest));
        return ApiResponse.ok();
    }

    /** A-S07 新增阶段 */
    @PostMapping("/{subjectId:\\d+}/stages")
    @RequirePermission("subject:add")
    public ApiResponse<Void> createStage(@PathVariable("subjectId") Long subjectId,
                                         @Valid @RequestBody SaveStageRequest request,
                                         HttpServletRequest servletRequest) {
        subjectAdminService.createStage(subjectId, request, WebUtils.getClientIp(servletRequest));
        return ApiResponse.ok();
    }

    /** A-S08 编辑阶段 */
    @PutMapping("/{subjectId:\\d+}/stages/{id:\\d+}")
    @RequirePermission("subject:edit")
    public ApiResponse<Void> updateStage(@PathVariable("subjectId") Long subjectId,
                                         @PathVariable("id") Long id,
                                         @Valid @RequestBody SaveStageRequest request,
                                         HttpServletRequest servletRequest) {
        subjectAdminService.updateStage(subjectId, id, request, WebUtils.getClientIp(servletRequest));
        return ApiResponse.ok();
    }

    /** A-S09 阶段排序 */
    @PutMapping("/{subjectId:\\d+}/stages/sort")
    @RequirePermission("subject:edit")
    public ApiResponse<Void> sortStage(@PathVariable("subjectId") Long subjectId,
                                       @Valid @RequestBody SortRequest request,
                                       HttpServletRequest servletRequest) {
        subjectAdminService.sortStage(subjectId, request, WebUtils.getClientIp(servletRequest));
        return ApiResponse.ok();
    }

    /** A-S10 阶段启用 / 停用 */
    @PutMapping("/{subjectId:\\d+}/stages/{id:\\d+}/status")
    @RequirePermission("subject:edit")
    public ApiResponse<Void> updateStageStatus(@PathVariable("subjectId") Long subjectId,
                                               @PathVariable("id") Long id,
                                               @Valid @RequestBody StageStatusRequest request,
                                               HttpServletRequest servletRequest) {
        subjectAdminService.updateStageStatus(subjectId, id, request,
                WebUtils.getClientIp(servletRequest));
        return ApiResponse.ok();
    }

    /** A-S11 删除阶段 */
    @DeleteMapping("/{subjectId:\\d+}/stages/{id:\\d+}")
    @RequirePermission("subject:delete")
    public ApiResponse<Void> deleteStage(@PathVariable("subjectId") Long subjectId,
                                         @PathVariable("id") Long id,
                                         HttpServletRequest servletRequest) {
        subjectAdminService.deleteStage(subjectId, id, WebUtils.getClientIp(servletRequest));
        return ApiResponse.ok();
    }
}
