package com.yunshu.zhixue.modules.portal.controller;

import com.yunshu.zhixue.common.response.ApiResponse;
import com.yunshu.zhixue.modules.portal.dto.PortalDtos;
import com.yunshu.zhixue.modules.portal.entity.WrongQuestion;
import com.yunshu.zhixue.modules.portal.service.PortalPracticeService;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 学员端刷题与错题本接口（P-P01/P-P02/P-W01~P-W05）。
 */
@RestController
@RequestMapping("/api/portal/v1")
public class PortalPracticeController {

    private final PortalPracticeService practiceService;

    public PortalPracticeController(PortalPracticeService practiceService) {
        this.practiceService = practiceService;
    }

    @PostMapping("/practice/start")
    public ApiResponse<Map<String, Object>> startPractice(
            @RequestBody PortalDtos.PracticeStartRequest request) {
        return ApiResponse.ok(practiceService.startPractice(request));
    }

    @PostMapping("/practice/{practiceId}/submit")
    public ApiResponse<Map<String, Object>> submitPractice(
            @PathVariable("practiceId") String practiceId,
            @RequestBody PortalDtos.PracticeSubmitRequest request) {
        return ApiResponse.ok(practiceService.submitPractice(practiceId, request));
    }

    @GetMapping("/practice/pool")
    public ApiResponse<List<Map<String, Object>>> practicePool() {
        return ApiResponse.ok(practiceService.practicePool());
    }

    @GetMapping("/wrong-questions/stats")
    public ApiResponse<Map<String, Object>> wrongStats() {
        return ApiResponse.ok(practiceService.wrongStats());
    }

    @GetMapping("/wrong-questions")
    public ApiResponse<Map<String, Object>> wrongList(
            @RequestParam(value = "status", required = false) Integer status,
            @RequestParam(value = "type", required = false) String type,
            @RequestParam(value = "days", required = false) Integer days,
            @RequestParam(value = "sort", required = false) String sort,
            @RequestParam(value = "page", defaultValue = "1") int page,
            @RequestParam(value = "pageSize", defaultValue = "10") int pageSize) {
        return ApiResponse.ok(practiceService.wrongList(status, type, days, sort, page, pageSize));
    }

    @PostMapping("/wrong-questions/{id}/mastered")
    public ApiResponse<Void> markMastered(@PathVariable("id") Long id) {
        practiceService.markMastered(id);
        return ApiResponse.ok();
    }

    @DeleteMapping("/wrong-questions/{id}")
    public ApiResponse<Void> removeWrong(@PathVariable("id") Long id) {
        practiceService.removeWrong(id);
        return ApiResponse.ok();
    }
}
