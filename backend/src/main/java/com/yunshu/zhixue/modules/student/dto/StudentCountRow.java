package com.yunshu.zhixue.modules.student.dto;

/**
 * 学员维度计数聚合行（如面试次数）。
 */
public class StudentCountRow {

    private Long studentId;
    private Long total;

    public Long getStudentId() {
        return studentId;
    }

    public void setStudentId(Long studentId) {
        this.studentId = studentId;
    }

    public Long getTotal() {
        return total;
    }

    public void setTotal(Long total) {
        this.total = total;
    }
}
