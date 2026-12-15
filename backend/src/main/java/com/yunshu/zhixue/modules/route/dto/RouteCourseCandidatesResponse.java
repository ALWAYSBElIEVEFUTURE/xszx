package com.yunshu.zhixue.modules.route.dto;

import java.util.List;

/**
 * 路线候选课程响应（A-R11）。
 */
public record RouteCourseCandidatesResponse(Long routeId, List<RouteCandidateGroup> groups) {
}
