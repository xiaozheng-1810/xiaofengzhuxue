package com.xiaofengzhuxue.common.api;

import com.fasterxml.jackson.databind.JsonMappingException;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.BindException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

@RestControllerAdvice
public class ApiErrors {
    private static final Logger log = LoggerFactory.getLogger(ApiErrors.class);

    @ExceptionHandler(ApiException.class)
    ResponseEntity<ApiResponse<Object>> handle(ApiException exception) {
        // A chat or download request can fail before any stream bytes have been sent.
        return ResponseEntity.status(exception.status()).contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                .body(ApiResponse.error(exception));
    }

    @ExceptionHandler(BindException.class)
    ResponseEntity<ApiResponse<Object>> validation(BindException exception) {
        var fields = exception.getBindingResult().getFieldErrors().stream()
                .map(error -> new ApiException.FieldIssue(error.getField(),
                        error.isBindingFailure() ? "格式无效" : error.getDefaultMessage()))
                .distinct()
                .toList();
        return handle(ApiException.invalid(fields));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<ApiResponse<Object>> invalidBody(HttpMessageNotReadableException exception) {
        if (exception.getCause() instanceof JsonMappingException mapping) {
            String field = mapping.getPath().stream()
                    .map(JsonMappingException.Reference::getFieldName)
                    .filter(name -> name != null)
                    .collect(Collectors.joining("."));
            if (!field.isEmpty()) {
                return handle(ApiException.invalid(field, "字段不存在或值的格式无效"));
            }
        }
        return handle(ApiException.invalid("body", "请提供有效的 JSON 请求体"));
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    ResponseEntity<ApiResponse<Object>> invalidParameter(MethodArgumentTypeMismatchException exception) {
        return handle(ApiException.invalid(exception.getName(), "格式无效"));
    }

    @ExceptionHandler(MissingServletRequestPartException.class)
    ResponseEntity<ApiResponse<Object>> missingPart(MissingServletRequestPartException exception) {
        return handle(ApiException.invalid(exception.getRequestPartName(), "缺少请求分片"));
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    ResponseEntity<ApiResponse<Object>> uploadTooLarge() {
        return handle(new ApiException(HttpStatus.PAYLOAD_TOO_LARGE, "FILE_TOO_LARGE", "上传文件超过大小限制"));
    }

    @ExceptionHandler({NoHandlerFoundException.class, NoResourceFoundException.class})
    ResponseEntity<ApiResponse<Object>> missing() {
        return handle(ApiException.notFound());
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    ResponseEntity<ApiResponse<Object>> unsupportedMethod(HttpRequestMethodNotSupportedException exception) {
        var error = new ApiException(HttpStatus.METHOD_NOT_ALLOWED, "METHOD_NOT_ALLOWED", "该地址不支持此请求方法");
        return ResponseEntity.status(error.status()).headers(exception.getHeaders()).body(ApiResponse.error(error));
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    ResponseEntity<ApiResponse<Object>> unsupportedMedia() {
        return handle(new ApiException(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "UNSUPPORTED_MEDIA_TYPE", "不支持该请求内容类型"));
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ApiResponse<Object>> unexpected(Exception exception) {
        log.error("请求处理异常，类型 {}", exception.getClass().getSimpleName());
        return handle(ApiException.internalError());
    }
}
