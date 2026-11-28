package com.xiaofengzhuxue.common.api;

import com.xiaofengzhuxue.common.web.TraceFilter;

public record ApiResponse<T>(String code, String message, T data, String traceId) {
    public static <T> ApiResponse<T> ok(T data) {
        return new ApiResponse<>("OK", "成功", data, TraceFilter.traceId());
    }

    public static ApiResponse<Object> error(ApiException error) {
        return new ApiResponse<>(error.code(), error.getMessage(), error.data(), TraceFilter.traceId());
    }
}
