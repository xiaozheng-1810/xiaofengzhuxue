package com.xiaofengzhuxue.common.web;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.PathItem.HttpMethod;
import io.swagger.v3.oas.models.headers.Header;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;
import java.time.Clock;
import java.time.ZoneOffset;
import java.util.Map;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class WebConfiguration {
    public static final ZoneOffset API_OFFSET = ZoneOffset.ofHours(8);
    private static final String SESSION = "sessionCookie";
    private static final String CSRF = "csrfToken";
    private static final Map<String, String> ERRORS = Map.of(
            "400", "INVALID_ARGUMENT · 参数无效",
            "401", "UNAUTHENTICATED · 会话无效",
            "403", "FORBIDDEN 或 CSRF_INVALID · 权限不足或令牌无效",
            "404", "NOT_FOUND · 资源不存在或不可访问",
            "409", "ALREADY_EXISTS · 学院编码已存在",
            "415", "UNSUPPORTED_MEDIA_TYPE · 请求内容类型不受支持",
            "500", "INTERNAL_ERROR · 服务暂时无法完成请求");

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    OpenAPI openAPI() {
        return new OpenAPI()
                .info(new Info().title("小蜂助学接口").version("v1")
                        .description("浏览器自动携带 JSESSIONID。写请求使用 /api/auth/csrf 返回的令牌，登录或退出后重新获取。"))
                .components(new Components()
                        .addSecuritySchemes(SESSION, new SecurityScheme().type(SecurityScheme.Type.APIKEY)
                                .in(SecurityScheme.In.COOKIE).name("JSESSIONID"))
                        .addSecuritySchemes(CSRF, new SecurityScheme().type(SecurityScheme.Type.APIKEY)
                                .in(SecurityScheme.In.HEADER).name("X-CSRF-TOKEN"))
                        .addSchemas("ErrorResponse", new ObjectSchema()
                                .addProperty("code", new StringSchema())
                                .addProperty("message", new StringSchema())
                                .addProperty("data", new ObjectSchema().nullable(true))
                                .addProperty("traceId", new StringSchema())))
                .addServersItem(new Server().url("/"));
    }

    @Bean
    OpenApiCustomizer roundOneApiContract() {
        return api -> {
            document(api, "/api/auth/csrf", HttpMethod.GET, false, false);
            document(api, "/api/auth/login", HttpMethod.POST, false, true, "400", "401", "403", "415");
            document(api, "/api/auth/me", HttpMethod.GET, true, false, "401");
            document(api, "/api/auth/logout", HttpMethod.POST, true, true, "401", "403");
            document(api, "/api/dictionaries/colleges", HttpMethod.GET, false, false);
            document(api, "/api/admin/dictionaries/colleges", HttpMethod.GET, true, false, "400", "401", "403");
            document(api, "/api/admin/dictionaries/colleges", HttpMethod.POST, true, true,
                    "400", "401", "403", "409", "415");
            document(api, "/api/admin/dictionaries/colleges/{itemId}", HttpMethod.PATCH, true, true,
                    "400", "401", "403", "404", "415");
            document(api, "/api/admin/audit-logs", HttpMethod.GET, true, false, "400", "401", "403");
        };
    }

    private static void document(OpenAPI api, String path, HttpMethod method, boolean session, boolean csrf,
                                 String... errorStatuses) {
        var item = api.getPaths().get(path);
        if (item == null || !item.readOperationsMap().containsKey(method)) {
            return;
        }
        var operation = item.readOperationsMap().get(method);
        if (session || csrf) {
            var security = new SecurityRequirement();
            if (session) security.addList(SESSION);
            if (csrf) security.addList(CSRF);
            operation.addSecurityItem(security);
        }

        var responses = operation.getResponses();
        for (String status : errorStatuses) {
            String description = ERRORS.get(status);
            if (path.equals("/api/auth/login") && status.equals("401")) {
                description = "INVALID_CREDENTIALS · 账号或密码不可用";
            }
            responses.addApiResponse(status, failureResponse(description));
        }
        responses.addApiResponse("500", failureResponse(ERRORS.get("500")));
        responses.values().forEach(response -> response.addHeaderObject("X-Trace-Id",
                new Header().description("与 JSON 响应的 traceId 一致").schema(new StringSchema())));
    }

    private static ApiResponse failureResponse(String description) {
        return new ApiResponse().description(description).content(new Content().addMediaType("application/json",
                new MediaType().schema(new Schema<>().$ref("#/components/schemas/ErrorResponse"))));
    }
}
