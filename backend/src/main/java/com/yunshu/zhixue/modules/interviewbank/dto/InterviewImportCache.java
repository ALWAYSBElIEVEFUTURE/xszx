package com.yunshu.zhixue.modules.interviewbank.dto;

import java.util.ArrayList;
import java.util.List;

/**
 * 面试题导入预览缓存（Redis，TTL 30min）。
 */
public class InterviewImportCache {

    private String fileName;

    private List<InterviewImportCacheRow> rows = new ArrayList<>();

    public String getFileName() {
        return fileName;
    }

    public void setFileName(String fileName) {
        this.fileName = fileName;
    }

    public List<InterviewImportCacheRow> getRows() {
        return rows;
    }

    public void setRows(List<InterviewImportCacheRow> rows) {
        this.rows = rows == null ? new ArrayList<>() : rows;
    }
}
