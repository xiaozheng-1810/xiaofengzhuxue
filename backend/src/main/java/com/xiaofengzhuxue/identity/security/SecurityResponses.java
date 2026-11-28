package com.xiaofengzhuxue.identity.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.xiaofengzhuxue.common.api.ApiException;
import com.xiaofengzhuxue.common.api.ApiResponse;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;

@Component
class SecurityResponses {
    private final ObjectMapper json;

    SecurityResponses(ObjectMapper json) {
        this.json = json;
    }

    void write(HttpServletResponse response, ApiException error) throws IOException {
        response.setStatus(error.status().value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setHeader("Cache-Control", "no-store");
        json.writeValue(response.getWriter(), ApiResponse.error(error));
    }
}
