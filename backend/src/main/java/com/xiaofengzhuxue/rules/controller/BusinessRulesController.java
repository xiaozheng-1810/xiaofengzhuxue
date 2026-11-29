package com.xiaofengzhuxue.rules.controller;

import com.xiaofengzhuxue.common.api.ApiResponse;
import com.xiaofengzhuxue.identity.service.SessionPrincipal;
import com.xiaofengzhuxue.rules.dto.BusinessRules;
import com.xiaofengzhuxue.rules.service.BusinessRulesService;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/business-rules")
public class BusinessRulesController {
    private final BusinessRulesService service;

    public BusinessRulesController(BusinessRulesService service) {
        this.service = service;
    }

    @GetMapping
    public ApiResponse<BusinessRules> get(@AuthenticationPrincipal SessionPrincipal actor,
                                          @RequestParam(required = false) String month) {
        return ApiResponse.ok(service.get(actor, month));
    }

    @PutMapping("/monthly-hour-limit")
    public ApiResponse<BusinessRules> limit(@AuthenticationPrincipal SessionPrincipal actor,
                                              @RequestBody @Valid BusinessRules.SetLimit request) {
        return ApiResponse.ok(service.setLimit(actor, request));
    }

    @PutMapping("/hourly-rate-tiers")
    public ApiResponse<BusinessRules> rates(@AuthenticationPrincipal SessionPrincipal actor,
                                              @RequestBody @Valid BusinessRules.SetRates request) {
        return ApiResponse.ok(service.setRates(actor, request));
    }

    @PutMapping("/default-appeal-period")
    public ApiResponse<BusinessRules> appealPeriod(@AuthenticationPrincipal SessionPrincipal actor,
                                                   @RequestBody @Valid BusinessRules.SetAppealDays request) {
        return ApiResponse.ok(service.setAppealDays(actor, request));
    }
}
