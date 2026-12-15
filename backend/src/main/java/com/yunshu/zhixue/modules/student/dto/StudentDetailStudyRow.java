package com.yunshu.zhixue.modules.student.dto;

/**
 * 学员详情学习统计行（A-U06）。
 */
public class StudentDetailStudyRow {

    private Long studyDays;
    private Long practiceCount;
    private Long accuracyRate;

    public Long getStudyDays() {
        return studyDays;
    }

    public void setStudyDays(Long studyDays) {
        this.studyDays = studyDays;
    }

    public Long getPracticeCount() {
        return practiceCount;
    }

    public void setPracticeCount(Long practiceCount) {
        this.practiceCount = practiceCount;
    }

    public Long getAccuracyRate() {
        return accuracyRate;
    }

    public void setAccuracyRate(Long accuracyRate) {
        this.accuracyRate = accuracyRate;
    }
}
