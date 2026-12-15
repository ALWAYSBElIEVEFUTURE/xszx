package com.yunshu.zhixue.modules.stats.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yunshu.zhixue.common.exception.BizException;
import com.yunshu.zhixue.common.exception.ErrorCode;
import com.yunshu.zhixue.common.response.PageResult;
import com.yunshu.zhixue.modules.stats.dto.DashboardOverview;
import com.yunshu.zhixue.modules.stats.dto.QuestionDistributionItem;
import com.yunshu.zhixue.modules.stats.dto.RecentActivityItem;
import com.yunshu.zhixue.modules.stats.dto.RecentActivityRow;
import com.yunshu.zhixue.modules.stats.dto.UserGrowthItem;
import com.yunshu.zhixue.modules.stats.mapper.StatsMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * 数据看板统计服务：查询时实时聚合，热点指标（概览/趋势/学科分布）缓存 5 分钟，
 * 最近活动列表不缓存（02 文档 D22）。
 */
@Service
public class StatsService {

    private static final Logger log = LoggerFactory.getLogger(StatsService.class);
    private static final ZoneId SHANGHAI = ZoneId.of("Asia/Shanghai");
    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ISO_LOCAL_DATE;
    private static final Duration CACHE_TTL = Duration.ofMinutes(5);
    private static final String CACHE_KEY_OVERVIEW = "stats:dashboard:overview";
    private static final String CACHE_KEY_USER_GROWTH = "stats:dashboard:user-growth:";
    private static final String CACHE_KEY_QUESTION_DISTRIBUTION = "stats:dashboard:question-distribution";

    private final StatsMapper statsMapper;
    private final StringRedisTemplate stringRedisTemplate;
    private final ObjectMapper objectMapper;

    public StatsService(StatsMapper statsMapper,
                        StringRedisTemplate stringRedisTemplate,
                        ObjectMapper objectMapper) {
        this.statsMapper = statsMapper;
        this.stringRedisTemplate = stringRedisTemplate;
        this.objectMapper = objectMapper;
    }

    public DashboardOverview getOverview() {
        return getCached(CACHE_KEY_OVERVIEW, new TypeReference<>() {
        }, this::loadOverview);
    }

    public List<UserGrowthItem> getUserGrowth(int range) {
        if (range != 7 && range != 30 && range != 90) {
            throw new BizException(ErrorCode.PARAM_INVALID, "range 仅支持 7、30、90");
        }
        return getCached(CACHE_KEY_USER_GROWTH + range, new TypeReference<>() {
        }, () -> loadUserGrowth(range));
    }

    public List<QuestionDistributionItem> getQuestionDistribution() {
        return getCached(CACHE_KEY_QUESTION_DISTRIBUTION, new TypeReference<>() {
        }, this::loadQuestionDistribution);
    }

    public PageResult<RecentActivityItem> getRecentActivities(int page, int pageSize) {
        if (page < 1 || pageSize < 1 || pageSize > 100) {
            throw new BizException(ErrorCode.PARAM_INVALID, "分页参数不合法");
        }
        long total = statsMapper.countOperationLogs();
        long offset = (long) (page - 1) * pageSize;
        List<RecentActivityRow> rows = statsMapper.selectRecentActivities(offset, pageSize);
        List<RecentActivityItem> list = rows.stream()
                .map(row -> new RecentActivityItem(row.getId(), row.getUserId(), row.getUsername(),
                        row.getAction(), row.getTargetType(), row.getTargetName(), row.getIp(),
                        row.getCreatedAt()))
                .toList();
        return PageResult.of(list, total, page, pageSize);
    }

    private DashboardOverview loadOverview() {
        LocalDate today = LocalDate.now(SHANGHAI);
        LocalDateTime todayStartUtc = toUtcStart(today);
        LocalDateTime yesterdayStartUtc = toUtcStart(today.minusDays(1));

        long subjectCount = statsMapper.countSubjects();
        long subjectNewCount = statsMapper.countSubjectsCreatedSince(todayStartUtc);
        long questionCount = statsMapper.countQuestions();
        long questionNewCount = statsMapper.countQuestionsCreatedSince(todayStartUtc);

        long studentCount = statsMapper.countStudents();
        long todayNewStudents = statsMapper.countStudentsCreatedSince(todayStartUtc);
        long yesterdayNewStudents = statsMapper.countStudentsCreatedSince(yesterdayStartUtc) - todayNewStudents;
        long yesterdayTotalStudents = studentCount - todayNewStudents;
        double studentGrowthRate = calculateGrowthRate(studentCount, yesterdayTotalStudents);

        long interviewCount = statsMapper.countInterviews();
        long interviewTodayCount = statsMapper.countInterviewsCreatedSince(todayStartUtc);

        return new DashboardOverview(subjectCount, subjectNewCount, questionCount, questionNewCount,
                studentCount, studentGrowthRate, interviewCount, interviewTodayCount);
    }

    private List<UserGrowthItem> loadUserGrowth(int range) {
        LocalDate today = LocalDate.now(SHANGHAI);
        LocalDate startDate = today.minusDays(range - 1L);
        LocalDateTime startUtc = toUtcStart(startDate);

        Map<LocalDate, Long> countByDate = new HashMap<>();
        for (Map<String, Object> row : statsMapper.selectDailyNewStudents(startUtc)) {
            LocalDate date = toLocalDate(row.get("stat_day"));
            if (date == null) {
                continue;
            }
            Object countValue = row.get("cnt");
            long count = countValue instanceof Number number ? number.longValue() : 0L;
            countByDate.merge(date, count, Long::sum);
        }

        List<UserGrowthItem> result = new ArrayList<>(range);
        for (int i = 0; i < range; i++) {
            LocalDate date = startDate.plusDays(i);
            result.add(new UserGrowthItem(date.format(DATE_FORMATTER), countByDate.getOrDefault(date, 0L)));
        }
        return result;
    }

    private List<QuestionDistributionItem> loadQuestionDistribution() {
        List<QuestionDistributionItem> result = new ArrayList<>();
        for (Map<String, Object> row : statsMapper.selectQuestionDistribution()) {
            Long subjectId = row.get("subject_id") instanceof Number number ? number.longValue() : null;
            String subjectName = row.get("subject_name") == null ? "" : String.valueOf(row.get("subject_name"));
            String icon = row.get("icon") == null ? "" : String.valueOf(row.get("icon"));
            String themeColor = row.get("theme_color") == null ? "#667eea" : String.valueOf(row.get("theme_color"));
            Object countValue = row.get("question_count");
            long questionCount = countValue instanceof Number number ? number.longValue() : 0L;
            result.add(new QuestionDistributionItem(subjectId, subjectName, icon, themeColor, questionCount));
        }
        return result;
    }

    private double calculateGrowthRate(long currentTotal, long previousTotal) {
        if (previousTotal <= 0) {
            return currentTotal > 0 ? 100.0 : 0.0;
        }
        BigDecimal rate = BigDecimal.valueOf(currentTotal - previousTotal)
                .multiply(BigDecimal.valueOf(100))
                .divide(BigDecimal.valueOf(previousTotal), 1, RoundingMode.HALF_UP);
        return rate.doubleValue();
    }

    private LocalDateTime toUtcStart(LocalDate shanghaiDate) {
        return shanghaiDate.atStartOfDay(SHANGHAI)
                .withZoneSameInstant(ZoneOffset.UTC)
                .toLocalDateTime();
    }

    private LocalDate toLocalDate(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof java.sql.Date sqlDate) {
            return sqlDate.toLocalDate();
        }
        if (value instanceof LocalDate localDate) {
            return localDate;
        }
        if (value instanceof LocalDateTime localDateTime) {
            return localDateTime.toLocalDate();
        }
        return LocalDate.parse(value.toString());
    }

    private <T> T getCached(String cacheKey, TypeReference<T> typeReference, Supplier<T> loader) {
        try {
            String cached = stringRedisTemplate.opsForValue().get(cacheKey);
            if (cached != null) {
                return objectMapper.readValue(cached, typeReference);
            }
        } catch (Exception ex) {
            log.warn("Read dashboard cache failed, key={}", cacheKey, ex);
        }
        T value = loader.get();
        try {
            stringRedisTemplate.opsForValue().set(cacheKey, objectMapper.writeValueAsString(value), CACHE_TTL);
        } catch (Exception ex) {
            log.warn("Write dashboard cache failed, key={}", cacheKey, ex);
        }
        return value;
    }
}
