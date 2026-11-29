package com.xiaofengzhuxue.settlement.dto;

import com.xiaofengzhuxue.common.api.PageQuery;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public class SettlementQuery extends PageQuery {
    @Pattern(regexp="[0-9]{4}-[0-9]{2}")
    private String month;
    @Size(max=32)
    private String status;
    @Size(max=20)
    private String studentId;
    @Size(max=20)
    private String unitId;
    @Size(max=20)
    private String statementId;

    public String getMonth() { return month; }
    public void setMonth(String value) { month = value; }
    public String getStatus() { return status; }
    public void setStatus(String value) { status = value; }
    public String getStudentId() { return studentId; }
    public void setStudentId(String value) { studentId = value; }
    public String getUnitId() { return unitId; }
    public void setUnitId(String value) { unitId = value; }
    public String getStatementId() { return statementId; }
    public void setStatementId(String value) { statementId = value; }
}
