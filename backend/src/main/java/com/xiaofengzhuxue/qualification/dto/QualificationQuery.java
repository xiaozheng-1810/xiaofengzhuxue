package com.xiaofengzhuxue.qualification.dto;

import com.xiaofengzhuxue.common.api.PageQuery;
import jakarta.validation.constraints.Pattern;

public class QualificationQuery extends PageQuery {
    @Pattern(regexp = "STUDENT|EMPLOYER")
    private String type;
    @Pattern(regexp = "PENDING|APPROVED|RETURNED")
    private String status;

    public String getType() { return type; }
    public void setType(String type) { this.type = type; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
}
