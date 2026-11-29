package com.xiaofengzhuxue.recruitment.dto;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public class ApplicationQuery extends RecruitmentQuery {
    @Pattern(regexp = "APPLYING|ASSIGNED|ENDED")
    private String view;
    @Size(max = 20)
    private String shiftId;

    public String getView() { return view; }
    public void setView(String value) { view = value; }
    public String getShiftId() { return shiftId; }
    public void setShiftId(String value) { shiftId = value; }
}
