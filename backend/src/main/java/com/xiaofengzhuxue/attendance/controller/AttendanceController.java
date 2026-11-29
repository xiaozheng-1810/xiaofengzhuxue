package com.xiaofengzhuxue.attendance.controller;

import com.xiaofengzhuxue.attendance.dto.AttendanceDto;
import com.xiaofengzhuxue.attendance.dto.AttendanceQuery;
import com.xiaofengzhuxue.attendance.service.AttendanceService;
import com.xiaofengzhuxue.common.api.ApiResponse;
import com.xiaofengzhuxue.common.api.PageResponse;
import com.xiaofengzhuxue.identity.service.SessionPrincipal;
import com.xiaofengzhuxue.recruitment.dto.ApplicationDto;
import jakarta.validation.Valid;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class AttendanceController {
    private final AttendanceService service;

    public AttendanceController(AttendanceService service) { this.service = service; }

    @PostMapping("/check-ins/matches")
    public ApiResponse<AttendanceDto.Matches> matches(@AuthenticationPrincipal SessionPrincipal actor,
            @Valid @RequestBody AttendanceDto.Match input) {
        return ApiResponse.ok(service.matches(actor, input));
    }

    @PostMapping("/check-ins")
    public ApiResponse<AttendanceDto.Checked> checkIn(@AuthenticationPrincipal SessionPrincipal actor,
            @Valid @RequestBody AttendanceDto.CheckIn input) {
        return ApiResponse.ok(service.checkIn(actor, input));
    }

    @GetMapping("/me/attendances")
    public ApiResponse<PageResponse<AttendanceDto.Attendance>> me(@AuthenticationPrincipal SessionPrincipal actor,
            @Valid @ParameterObject @ModelAttribute AttendanceQuery query) {
        return ApiResponse.ok(service.list(actor, null, query));
    }

    @GetMapping("/me/attendances/{assignmentId}")
    public ApiResponse<AttendanceDto.Attendance> studentDetail(@AuthenticationPrincipal SessionPrincipal actor,
            @PathVariable String assignmentId) {
        return ApiResponse.ok(service.studentDetail(actor, assignmentId));
    }

    @GetMapping("/employer/shifts/{shiftId}/attendances")
    public ApiResponse<PageResponse<AttendanceDto.Attendance>> shift(@AuthenticationPrincipal SessionPrincipal actor,
            @PathVariable String shiftId, @Valid @ParameterObject @ModelAttribute AttendanceQuery query) {
        return ApiResponse.ok(service.list(actor, shiftId, query));
    }

    @PostMapping("/me/assignments/{assignmentId}/makeup-requests")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<AttendanceDto.MakeupRequest> makeup(@AuthenticationPrincipal SessionPrincipal actor,
            @PathVariable String assignmentId, @Valid @RequestBody AttendanceDto.Makeup input) {
        return ApiResponse.ok(service.submitMakeup(actor, assignmentId, input));
    }

    @PostMapping("/employer/assignments/{assignmentId}/attendance/no-show")
    public ApiResponse<AttendanceDto.Attendance> noShow(@AuthenticationPrincipal SessionPrincipal actor,
            @PathVariable String assignmentId, @Valid @RequestBody ApplicationDto.Leave input) {
        return ApiResponse.ok(service.noShow(actor, assignmentId, input.reason()));
    }

    @GetMapping("/employer/makeup-requests")
    public ApiResponse<PageResponse<AttendanceDto.MakeupRequest>> makeups(@AuthenticationPrincipal SessionPrincipal actor,
            @Valid @ParameterObject @ModelAttribute AttendanceQuery query) {
        return ApiResponse.ok(service.makeups(actor, query));
    }

    @PostMapping("/employer/makeup-requests/{makeupId}/review")
    public ApiResponse<AttendanceDto.MakeupResult> review(@AuthenticationPrincipal SessionPrincipal actor,
            @PathVariable String makeupId, @Valid @RequestBody AttendanceDto.Decision input) {
        return ApiResponse.ok(service.review(actor, makeupId, input));
    }
}
