package com.yunshu.zhixue.modules.student.dto;

import java.math.BigDecimal;

/**
 * 学员学习统计聚合行（practice_record 批量聚合）。
 */
public class StudentStudyAggRow {

    private Long studentId;
    private Long studyDays;
    private Long practiceCount;
    private Long accuracyRate;

    public Long getStudentId() {
        return studentId;
    }

    public void setStudentId(Long studentId) {
        this.studentId = studentId;
    }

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
