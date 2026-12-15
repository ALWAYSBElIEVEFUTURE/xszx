package com.yunshu.zhixue.modules.course.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * 新增 / 编辑课程请求（A-C03 / A-C04）。
 * subjectId 为主学科（空 = 其他学科）；subjectIds 为额外关联学科（编辑时 null = 不修改，[] = 清空）。
 */
public class SaveCourseRequest {

    @NotBlank(message = "课程名称不能为空")
    @Size(max = 100, message = "课程名称不能超过100个字符")
    private String name;

    @Size(max = 20, message = "BV号不能超过20个字符")
    private String bvid;

    @Size(max = 500, message = "封面地址不能超过500个字符")
    private String coverUrl;

    @NotNull(message = "时长不能为空")
    @Min(value = 1, message = "时长必须大于0分钟")
    @Max(value = 1000000, message = "时长不能超过1000000分钟")
    private Integer durationMinutes;

    @Min(value = 1, message = "来源取值不合法")
    @Max(value = 2, message = "来源取值不合法")
    private Integer source;

    @Size(max = 500, message = "课程链接不能超过500个字符")
    private String link;

    private Long subjectId;

    private List<Long> subjectIds;

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getBvid() {
        return bvid;
    }

    public void setBvid(String bvid) {
        this.bvid = bvid;
    }

    public String getCoverUrl() {
        return coverUrl;
    }

    public void setCoverUrl(String coverUrl) {
        this.coverUrl = coverUrl;
    }

    public Integer getDurationMinutes() {
        return durationMinutes;
    }

    public void setDurationMinutes(Integer durationMinutes) {
        this.durationMinutes = durationMinutes;
    }

    public Integer getSource() {
        return source;
    }

    public void setSource(Integer source) {
        this.source = source;
    }

    public String getLink() {
        return link;
    }

    public void setLink(String link) {
        this.link = link;
    }

    public Long getSubjectId() {
        return subjectId;
    }

    public void setSubjectId(Long subjectId) {
        this.subjectId = subjectId;
    }

    public List<Long> getSubjectIds() {
        return subjectIds;
    }

    public void setSubjectIds(List<Long> subjectIds) {
        this.subjectIds = subjectIds;
    }
}
