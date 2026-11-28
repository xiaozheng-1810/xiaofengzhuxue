package com.xiaofengzhuxue.dictionary.dto;

import com.xiaofengzhuxue.common.api.PageQuery;
import jakarta.validation.constraints.Size;

public class DictionaryQuery extends PageQuery {
    private Boolean active;

    @Size(max = 100, message = "检索关键词最多 100 个字符")
    private String keyword;

    public Boolean getActive() { return active; }
    public void setActive(Boolean active) { this.active = active; }
    public String getKeyword() { return keyword; }
    public void setKeyword(String keyword) { this.keyword = keyword; }
}
