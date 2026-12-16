package com.yunshu.zhixue.modules.portal.controller;

import com.yunshu.zhixue.common.response.ApiResponse;
import com.yunshu.zhixue.modules.portal.service.PortalContentService;
import com.yunshu.zhixue.modules.portal.service.PortalPracticeService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 学员端题库浏览接口（P-B01 ~ P-B04）。
 */
@RestController
@RequestMapping("/api/portal/v1")
public class PortalQuestionController {

    private final PortalContentService contentService;
    private final PortalPracticeService practiceService;

    public PortalQuestionController(PortalContentService contentService,
                                    PortalPracticeService practiceService) {
        this.contentService = contentService;
        this.practiceService = practiceService;
    }

    @GetMapping("/subjects")
    public ApiResponse<List<Map<String, Object>>> listSubjects() {
        return ApiResponse.ok(contentService.listSubjects());
    }

    @GetMapping("/subjects/{subjectId}/stages")
    public ApiResponse<List<Map<String, Object>>> listStages(@PathVariable("subjectId") Long subjectId) {
        return ApiResponse.ok(contentService.listStages(subjectId));
    }

    @GetMapping("/questions")
    public ApiResponse<Map<String, Object>> listQuestions(
            @RequestParam(value = "subjectId", required = false) Long subjectId,
            @RequestParam(value = "stageId", required = false) Long stageId,
            @RequestParam(value = "type", required = false) Integer type,
            @RequestParam(value = "difficulty", required = false) Integer difficulty,
            @RequestParam(value = "keyword", required = false) String keyword,
            @RequestParam(value = "page", defaultValue = "1") int page,
            @RequestParam(value = "pageSize", defaultValue = "10") int pageSize) {
        return ApiResponse.ok(contentService.listQuestions(subjectId, stageId, type, difficulty,
                keyword, page, pageSize));
    }

    @GetMapping("/questions/full")
    public ApiResponse<List<Map<String, Object>>> questionPool() {
        return ApiResponse.ok(practiceService.practicePool());
    }

    @GetMapping("/questions/{id}")
    public ApiResponse<Map<String, Object>> questionDetail(@PathVariable("id") Long id) {
        return ApiResponse.ok(contentService.questionDetail(id));
    }
}
