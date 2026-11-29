package com.xiaofengzhuxue.workhour.dto;

import com.xiaofengzhuxue.recruitment.dto.ApplicationQuery;
import jakarta.validation.constraints.Pattern;

public class WorkQuery extends ApplicationQuery {
    @Pattern(regexp = "[0-9]{4}-[0-9]{2}")
    private String month;

    public String getMonth() { return month; }
    public void setMonth(String month) { this.month = month; }
}
