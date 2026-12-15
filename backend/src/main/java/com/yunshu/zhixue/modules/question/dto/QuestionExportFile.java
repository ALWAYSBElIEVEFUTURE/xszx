package com.yunshu.zhixue.modules.question.dto;

/**
 * 题目导出文件（Excel 字节流 + 下载文件名）。
 */
public record QuestionExportFile(byte[] content, String fileName) {
}
