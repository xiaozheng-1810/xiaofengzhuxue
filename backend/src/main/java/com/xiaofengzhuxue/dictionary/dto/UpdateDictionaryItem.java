package com.xiaofengzhuxue.dictionary.dto;

import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import jakarta.validation.constraints.Size;

public class UpdateDictionaryItem {
    @Size(max = 100, message = "学院名称最多 100 个字符")
    private String name;
    private Boolean active;

    public String getName() { return name; }
    public Boolean getActive() { return active; }

    @JsonSetter(nulls = Nulls.FAIL)
    public void setName(String name) { this.name = name; }

    @JsonSetter(nulls = Nulls.FAIL)
    public void setActive(Boolean active) { this.active = active; }
}
