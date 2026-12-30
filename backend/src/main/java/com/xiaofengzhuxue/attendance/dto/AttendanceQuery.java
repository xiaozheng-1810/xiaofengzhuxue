package com.xiaofengzhuxue.attendance.dto;

import com.xiaofengzhuxue.recruitment.dto.ApplicationQuery;
import jakarta.validation.constraints.Pattern;

public class AttendanceQuery extends ApplicationQuery {
    @Pattern(regexp = "LATE|EARLY_LEAVE|MISSING_IN|MISSING_OUT|LOCATION_ABNORMAL")
    private String flag;

    public String getFlag() { return flag; }
    public void setFlag(String value) { flag = value; }
}
