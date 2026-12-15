package com.yunshu.zhixue.common.constant;

/**
 * 跨模块共享常量（业务阈值以需求文档 3.2 与设计文档为准）。
 */
public final class AppConstants {

    private AppConstants() {
    }

    public static final int DEFAULT_PAGE_NUMBER = 1;
    public static final int DEFAULT_PAGE_SIZE = 10;
    public static final int MAX_PAGE_SIZE = 100;

    /** AI 面试每日配额（次） */
    public static final int INTERVIEW_DAILY_QUOTA = 5;
    /** 验证码发送间隔（秒）与每日上限（次） */
    public static final int CAPTCHA_INTERVAL_SECONDS = 60;
    public static final int CAPTCHA_DAILY_LIMIT = 10;
    /** 登录连续密码错误锁定阈值与锁定时长（分钟） */
    public static final int LOGIN_FAIL_LOCK_THRESHOLD = 5;
    public static final int LOGIN_FAIL_LOCK_MINUTES = 5;
    /** 简答批改通过分 */
    public static final int SHORT_ANSWER_PASS_SCORE = 6;
}
