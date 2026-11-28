package com.xiaofengzhuxue.dictionary.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateDictionaryItem(
        @NotBlank(message = "请输入学院编码") @Size(max = 64, message = "学院编码最多 64 个字符") String code,
        @NotBlank(message = "请输入学院名称") @Size(max = 100, message = "学院名称最多 100 个字符") String name) {}
