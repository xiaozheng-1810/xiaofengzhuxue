package com.xiaofengzhuxue.identity.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record LoginRequest(
        @NotBlank(message = "请输入账号") @Size(max = 80, message = "账号最多 80 个字符") String username,
        @NotBlank(message = "请输入密码") @Size(max = 72, message = "密码长度无效")
        @Schema(format = "password", accessMode = Schema.AccessMode.WRITE_ONLY) String password) {}
