package com.yunshu.zhixue.modules.course.dto;

import java.util.ArrayList;
import java.util.List;

/**
 * 课程批量导入预览缓存（Redis，TTL 30min），确认导入时按缓存行落库。
 */
public class CourseImportCache {

    private String fileName;

    private List<CourseImportCacheRow> rows = new ArrayList<>();

    public String getFileName() {
        return fileName;
    }

    public void setFileName(String fileName) {
        this.fileName = fileName;
    }

    public List<CourseImportCacheRow> getRows() {
        return rows;
    }

    public void setRows(List<CourseImportCacheRow> rows) {
        this.rows = rows == null ? new ArrayList<>() : rows;
    }
}
