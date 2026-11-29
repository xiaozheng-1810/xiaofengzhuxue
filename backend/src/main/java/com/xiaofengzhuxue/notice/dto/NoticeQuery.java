package com.xiaofengzhuxue.notice.dto;

import com.xiaofengzhuxue.common.api.PageQuery;
import jakarta.validation.constraints.Size;

public class NoticeQuery extends PageQuery {
    private Boolean unread;
    @Size(max = 64)
    private String type;

    public Boolean getUnread() { return unread; }
    public void setUnread(Boolean value) { unread = value; }
    public String getType() { return type; }
    public void setType(String value) { type = value; }
}
