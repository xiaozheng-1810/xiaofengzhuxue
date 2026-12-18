package com.xiaofengzhuxue.report.dto;

import com.xiaofengzhuxue.common.api.PageQuery;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public class ReportQuery extends PageQuery {
    @Pattern(regexp = "[0-9]{4}-[0-9]{2}")
    private String month;
    @Size(max = 20)
    private String unitId;
    @Size(max = 20)
    private String postId;
    @Size(max = 20)
    private String studentId;

    public String getMonth() { return month; }
    public void setMonth(String month) { this.month = month; }
    public String getUnitId() { return unitId; }
    public void setUnitId(String unitId) { this.unitId = unitId; }
    public String getPostId() { return postId; }
    public void setPostId(String postId) { this.postId = postId; }
    public String getStudentId() { return studentId; }
    public void setStudentId(String studentId) { this.studentId = studentId; }
}
