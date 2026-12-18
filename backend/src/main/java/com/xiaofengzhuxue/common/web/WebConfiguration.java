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
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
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
            "403", "FORBIDDEN、QUALIFICATION_REQUIRED 或 CSRF_INVALID",
            "404", "NOT_FOUND · 资源不存在或不可访问",
            "409", "业务状态冲突，具体结果以响应 code 为准",
            "413", "FILE_TOO_LARGE · 文件超过大小限制",
            "415", "UNSUPPORTED_MEDIA_TYPE · 请求内容类型不受支持",
            "500", "INTERNAL_ERROR · 服务暂时无法完成请求");
    private static final Set<String> PUBLIC_GET = Set.of("/api/auth/csrf", "/api/dictionaries/colleges",
            "/api/dictionaries/post-categories", "/api/dictionaries/unit-types", "/api/posts", "/api/posts/{postId}", "/api/posts/locations");
    private static final Set<String> ANONYMOUS_POST = Set.of("/api/auth/login",
            "/api/auth/registrations/student", "/api/auth/registrations/employer");
    private static final Set<String> MULTIPART = Set.of("/api/auth/registrations/employer",
            "/api/me/qualification/resubmit", "/api/admin/kb/documents");
    private static final Map<String, Set<String>> QUERY_FIELDS = Map.ofEntries(
            Map.entry("/api/posts", Set.of("keyword", "postNo", "categoryId", "locationId", "from", "to")),
            Map.entry("/api/employer/posts", Set.of("status", "keyword")),
            Map.entry("/api/post-reviews", Set.of("status", "unitId")),
            Map.entry("/api/employer/shifts", Set.of("postId", "from", "to", "status")),
            Map.entry("/api/employer/shifts/{shiftId}/roster", Set.of("status")),
            Map.entry("/api/employer/shifts/{shiftId}/applications", Set.of("status", "keyword")),
            Map.entry("/api/me/shifts", Set.of("view", "from", "to")),
            Map.entry("/api/me/invitations", Set.of("status")),
            Map.entry("/api/employer/invitations", Set.of("shiftId", "status")),
            Map.entry("/api/employer/leave-requests", Set.of("shiftId", "status")),
            Map.entry("/api/employer/shift-change-requests", Set.of("shiftId", "status")),
            Map.entry("/api/me/shift-change-requests", Set.of("status")),
            Map.entry("/api/me/attendances", Set.of("from", "to", "status", "flag")),
            Map.entry("/api/employer/shifts/{shiftId}/attendances", Set.of("status", "flag")),
            Map.entry("/api/employer/makeup-requests", Set.of("shiftId", "status")),
            Map.entry("/api/me/work-hours", Set.of("month", "status")),
            Map.entry("/api/employer/work-hours", Set.of("month", "shiftId", "status")),
            Map.entry("/api/center/work-hours", Set.of("month", "unitId", "status")),
            Map.entry("/api/employer/overtime-cases", Set.of("month", "status")),
            Map.entry("/api/center/overtime-cases", Set.of("month", "unitId", "status")),
            Map.entry("/api/center/settlements", Set.of("month", "status", "studentId", "unitId")),
            Map.entry("/api/employer/settlements", Set.of("month", "status")),
            Map.entry("/api/me/settlements", Set.of("month")),
            Map.entry("/api/appeals", Set.of("month", "status", "statementId")));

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
    OpenApiCustomizer apiContract() {
        return api -> api.getPaths().forEach((path, item) -> {
            if (path.startsWith("/api/")) item.readOperationsMap().forEach((method, operation) -> {
                var fields = QUERY_FIELDS.get(path);
                if (method == HttpMethod.GET && fields != null && operation.getParameters() != null) {
                    operation.setParameters(operation.getParameters().stream().filter(parameter ->
                            !"query".equals(parameter.getIn()) || fields.contains(parameter.getName())
                                    || Set.of("page", "pageSize").contains(parameter.getName())).toList());
                }
                boolean write = method != HttpMethod.GET && method != HttpMethod.HEAD;
                boolean session = write ? !ANONYMOUS_POST.contains(path) : !PUBLIC_GET.contains(path);
                var errors = new ArrayList<String>();
                if (operation.getRequestBody() != null || operation.getParameters() != null) errors.add("400");
                if (session || "/api/auth/login".equals(path)) errors.add("401");
                if (session || write) errors.add("403");
                if (path.contains("{")) errors.add("404");
                if (write && !path.equals("/api/auth/login") && !path.equals("/api/auth/logout")) errors.add("409");
                if (method == HttpMethod.POST && MULTIPART.contains(path)) errors.add("413");
                if (operation.getRequestBody() != null) errors.add("415");
                document(operation, path, session, write, errors);
                if (path.endsWith("/proof")) {
                    var response = operation.getResponses().get("200");
                    if (response != null) {
                        var content = new Content();
                        for (String type : List.of("application/pdf", "image/jpeg", "image/png")) {
                            content.addMediaType(type, new MediaType().schema(new StringSchema().format("binary")));
                        }
                        response.content(content);
                    }
                }
            });
        });
    }

    private static void document(io.swagger.v3.oas.models.Operation operation, String path, boolean session,
                                 boolean csrf, Iterable<String> errorStatuses) {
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
