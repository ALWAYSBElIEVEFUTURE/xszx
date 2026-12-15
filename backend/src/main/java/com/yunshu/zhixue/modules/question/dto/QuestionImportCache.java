package com.yunshu.zhixue.modules.question.dto;

import java.util.ArrayList;
import java.util.List;

/**
 * 题目批量导入预览缓存（Redis，TTL 30min）。
 */
public class QuestionImportCache {

    private String fileName;

    private List<QuestionImportCacheRow> rows = new ArrayList<>();

    public String getFileName() {
        return fileName;
    }

    public void setFileName(String fileName) {
        this.fileName = fileName;
    }

    public List<QuestionImportCacheRow> getRows() {
        return rows;
    }

    public void setRows(List<QuestionImportCacheRow> rows) {
        this.rows = rows == null ? new ArrayList<>() : rows;
    }
}
