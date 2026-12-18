package com.xiaofengzhuxue.dashboard.controller;

import com.xiaofengzhuxue.common.api.ApiResponse;
import com.xiaofengzhuxue.common.api.PageQuery;
import com.xiaofengzhuxue.common.api.PageResponse;
import com.xiaofengzhuxue.dashboard.dto.DashboardDto;
import com.xiaofengzhuxue.dashboard.service.DashboardService;
import com.xiaofengzhuxue.identity.service.SessionPrincipal;
import com.xiaofengzhuxue.recruitment.dto.RecruitmentDto.Shift;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class DashboardController {
    private final DashboardService dashboards;

    public DashboardController(DashboardService dashboards) {
        this.dashboards = dashboards;
    }

    @GetMapping("/me/dashboard")
    @Operation(summary = "学生首页", description = "已获准学生。班次、待办和未读消息仅限本人。")
    public ApiResponse<DashboardDto.Student> student(@AuthenticationPrincipal SessionPrincipal actor) {
        return ApiResponse.ok(dashboards.student(actor));
    }

    @GetMapping("/employer/dashboard")
    @Operation(summary = "用工方工作台", description = "已获准用工方。班次和待办按本单位及操作权限返回。")
    public ApiResponse<DashboardDto.Employer> employer(@AuthenticationPrincipal SessionPrincipal actor) {
        return ApiResponse.ok(dashboards.employer(actor));
    }

    @GetMapping("/employer/dashboard/shifts")
    @Operation(summary = "用工方待办班次", description = "按本单位待办筛选，每班一行。todo 可选 APPLICATION、WAITLIST、LEAVE_REVIEW、SHIFT_CHANGE、MAKEUP_REVIEW。")
    public ApiResponse<PageResponse<Shift>> todoShifts(@AuthenticationPrincipal SessionPrincipal actor,
            @RequestParam String todo, @Valid @ParameterObject @ModelAttribute PageQuery query) {
        return ApiResponse.ok(dashboards.todoShifts(actor, todo, query));
    }

    @GetMapping("/center/dashboard")
    @Operation(summary = "中心审核工作台", description = "按资助管理中心经办人获准的业务审核权限返回待办。")
    public ApiResponse<DashboardDto.Center> center(@AuthenticationPrincipal SessionPrincipal actor) {
        return ApiResponse.ok(dashboards.center(actor));
    }
}
