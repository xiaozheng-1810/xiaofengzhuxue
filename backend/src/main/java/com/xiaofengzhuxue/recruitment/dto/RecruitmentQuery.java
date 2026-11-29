package com.xiaofengzhuxue.recruitment.dto;

import com.xiaofengzhuxue.common.api.PageQuery;
import jakarta.validation.constraints.Size;
import java.time.OffsetDateTime;
import org.springframework.format.annotation.DateTimeFormat;

public class RecruitmentQuery extends PageQuery {
    @Size(max = 160)
    private String keyword;
    @Size(max = 64)
    private String postNo;
    @Size(max = 20)
    private String categoryId;
    @Size(max = 20)
    private String locationId;
    @Size(max = 20)
    private String postId;
    @Size(max = 20)
    private String unitId;
    @Size(max = 32)
    private String status;

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
    private OffsetDateTime from;
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
    private OffsetDateTime to;

    public String getKeyword() { return keyword; }
    public void setKeyword(String value) { keyword = value; }
    public String getPostNo() { return postNo; }
    public void setPostNo(String value) { postNo = value; }
    public String getCategoryId() { return categoryId; }
    public void setCategoryId(String value) { categoryId = value; }
    public String getLocationId() { return locationId; }
    public void setLocationId(String value) { locationId = value; }
    public String getPostId() { return postId; }
    public void setPostId(String value) { postId = value; }
    public String getUnitId() { return unitId; }
    public void setUnitId(String value) { unitId = value; }
    public String getStatus() { return status; }
    public void setStatus(String value) { status = value; }
    public OffsetDateTime getFrom() { return from; }
    public void setFrom(OffsetDateTime value) { from = value; }
    public OffsetDateTime getTo() { return to; }
    public void setTo(OffsetDateTime value) { to = value; }
}
