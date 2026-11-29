package com.xiaofengzhuxue.common.api;

public record BatchItem<T>(String key, String code, String message, T data) {
    public static <T> BatchItem<T> success(String key, T data) {
        return new BatchItem<>(key, "OK", "成功", data);
    }

    public static <T> BatchItem<T> failure(String key, ApiException error) {
        return new BatchItem<>(key, error.code(), error.getMessage(), null);
    }
}
