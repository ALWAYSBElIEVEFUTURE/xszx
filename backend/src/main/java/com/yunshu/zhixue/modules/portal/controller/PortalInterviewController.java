package com.yunshu.zhixue.modules.portal.controller;

import com.yunshu.zhixue.common.response.ApiResponse;
import com.yunshu.zhixue.modules.portal.dto.PortalDtos;
import com.yunshu.zhixue.modules.portal.service.PortalInterviewService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 学员端 AI 面试接口（P-I01 ~ P-I08）。
 */
@RestController
@RequestMapping("/api/portal/v1/interview")
public class PortalInterviewController {

    private final PortalInterviewService interviewService;

    public PortalInterviewController(PortalInterviewService interviewService) {
        this.interviewService = interviewService;
    }

    @GetMapping("/config")
    public ApiResponse<Map<String, Object>> config() {
        return ApiResponse.ok(interviewService.config());
    }

    @PostMapping("/sessions")
    public ApiResponse<Map<String, Object>> startSession(
            @RequestBody PortalDtos.InterviewStartRequest request) {
        return ApiResponse.ok(interviewService.startSession(request));
    }

    @PostMapping("/sessions/{id}/answers")
    public ApiResponse<Map<String, Object>> gradeAnswer(
            @PathVariable("id") String sessionId,
            @RequestBody PortalDtos.InterviewGradeRequest request) {
        return ApiResponse.ok(interviewService.gradeAnswer(sessionId, request));
    }

    @PostMapping("/sessions/{id}/finish")
    public ApiResponse<Map<String, Object>> finishSession(
            @PathVariable("id") String sessionId,
            @RequestBody(required = false) PortalDtos.InterviewFinishRequest request) {
        return ApiResponse.ok(interviewService.finishSession(sessionId, request));
    }

    @GetMapping("/reports/{id}")
    public ApiResponse<Map<String, Object>> reportDetail(@PathVariable("id") Long id) {
        return ApiResponse.ok(interviewService.reportDetail(id));
    }

    @PostMapping("/reports/{id}/regenerate")
    public ApiResponse<Map<String, Object>> regenerateReport(@PathVariable("id") Long id) {
        return ApiResponse.ok(interviewService.regenerateReport(id));
    }

    @GetMapping("/records")
    public ApiResponse<Map<String, Object>> records(
            @RequestParam(value = "page", defaultValue = "1") int page,
            @RequestParam(value = "pageSize", defaultValue = "10") int pageSize) {
        return ApiResponse.ok(interviewService.records(page, pageSize));
    }

    @GetMapping("/records/stats")
    public ApiResponse<Map<String, Object>> recordStats() {
        return ApiResponse.ok(interviewService.recordStats());
    }
}
