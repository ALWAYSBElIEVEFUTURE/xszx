package com.yunshu.zhixue.modules.student.dto;

/**
 * 学员导出文件（Excel 字节流 + 下载文件名）。
 */
public record StudentExportFile(byte[] content, String fileName) {
}
