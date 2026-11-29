package com.xiaofengzhuxue.common.api;

import java.util.List;
import org.springframework.http.HttpStatus;

public final class ApiException extends RuntimeException {
    private final HttpStatus status;
    private final String code;
    private final Object data;

    public ApiException(HttpStatus status, String code, String message) {
        this(status, code, message, null);
    }

    private ApiException(HttpStatus status, String code, String message, Object data) {
        super(message);
        this.status = status;
        this.code = code;
        this.data = data;
    }

    public HttpStatus status() {
        return status;
    }

    public String code() {
        return code;
    }

    public Object data() {
        return data;
    }

    public static ApiException invalid(String field, String message) {
        return invalid(List.of(new FieldIssue(field, message)));
    }

    public static ApiException invalid(List<FieldIssue> fields) {
        return new ApiException(HttpStatus.BAD_REQUEST, "INVALID_ARGUMENT", "请检查提交的信息", new FieldIssues(fields));
    }

    public static ApiException unauthenticated() {
        return new ApiException(HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", "请先登录");
    }

    public static ApiException forbidden() {
        return new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN", "当前账号没有操作权限");
    }

    public static ApiException csrfInvalid() {
        return new ApiException(HttpStatus.FORBIDDEN, "CSRF_INVALID", "安全令牌已失效，请重试");
    }

    public static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "资源不存在或不可访问");
    }

    public static ApiException conflict(String message) {
        return new ApiException(HttpStatus.CONFLICT, "STATE_CONFLICT", message);
    }

    public static ApiException conflict(String code, String message, Object data) {
        return new ApiException(HttpStatus.CONFLICT, code, message, data);
    }

    public static ApiException duplicate(String message) {
        return new ApiException(HttpStatus.CONFLICT, "ALREADY_EXISTS", message);
    }

    public static ApiException internalError() {
        return new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR", "服务暂时无法完成请求");
    }

    public record FieldIssue(String field, String message) {}

    public record FieldIssues(List<FieldIssue> fields) {}
}
