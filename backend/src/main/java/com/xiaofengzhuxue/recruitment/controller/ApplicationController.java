package com.xiaofengzhuxue.recruitment.controller;

import com.xiaofengzhuxue.common.api.ApiResponse;
import com.xiaofengzhuxue.common.api.BatchItem;
import com.xiaofengzhuxue.common.api.PageResponse;
import com.xiaofengzhuxue.identity.service.SessionPrincipal;
import com.xiaofengzhuxue.recruitment.dto.ApplicationDto;
import com.xiaofengzhuxue.recruitment.dto.ApplicationQuery;
import com.xiaofengzhuxue.recruitment.dto.RecruitmentDto;
import com.xiaofengzhuxue.recruitment.service.ApplicationService;
import com.xiaofengzhuxue.recruitment.service.PlacementService;
import jakarta.validation.Valid;
import java.util.List;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class ApplicationController {
    private final ApplicationService applications;
    private final PlacementService placements;

    public ApplicationController(ApplicationService applications, PlacementService placements) {
        this.applications = applications;
        this.placements = placements;
    }

    @PostMapping("/applications")
    public ApiResponse<List<BatchItem<ApplicationDto.Application>>> batchApply(@AuthenticationPrincipal SessionPrincipal actor,
            @Valid @RequestBody ApplicationDto.Apply input) {
        return ApiResponse.ok(applications.apply(actor, input));
    }

    @PostMapping("/applications/{applicationId}/withdraw")
    public ApiResponse<ApplicationDto.Application> withdraw(@AuthenticationPrincipal SessionPrincipal actor,
            @PathVariable String applicationId) {
        return ApiResponse.ok(applications.withdraw(actor, applicationId));
    }

    @GetMapping("/me/shifts")
    public ApiResponse<PageResponse<ApplicationDto.MyShift>> myShifts(@AuthenticationPrincipal SessionPrincipal actor,
            @Valid @ParameterObject @ModelAttribute ApplicationQuery query) {
        return ApiResponse.ok(applications.myShifts(actor, query));
    }

    @GetMapping("/me/shifts/{shiftId}")
    public ApiResponse<ApplicationDto.MyShift> myShift(@AuthenticationPrincipal SessionPrincipal actor,
            @PathVariable String shiftId, @RequestParam(required = false) String applicationId,
            @RequestParam(required = false) String assignmentId) {
        return ApiResponse.ok(applications.myShift(actor, shiftId, applicationId, assignmentId));
    }

    @GetMapping("/employer/shifts/{shiftId}/applications")
    public ApiResponse<PageResponse<ApplicationDto.Application>> candidates(@AuthenticationPrincipal SessionPrincipal actor,
            @PathVariable String shiftId, @Valid @ParameterObject @ModelAttribute ApplicationQuery query) {
        return ApiResponse.ok(applications.candidates(actor, shiftId, query));
    }

    @GetMapping("/employer/shifts/{shiftId}/roster")
    public ApiResponse<ApplicationService.Roster> roster(@AuthenticationPrincipal SessionPrincipal actor,
            @PathVariable String shiftId, @Valid @ParameterObject @ModelAttribute ApplicationQuery query) {
        return ApiResponse.ok(applications.roster(actor, shiftId, query));
    }

    @PostMapping("/applications/{applicationId}/approve")
    public ApiResponse<ApplicationDto.HireResult> reviewApplication(@AuthenticationPrincipal SessionPrincipal actor,
            @PathVariable String applicationId, @Valid @RequestBody ApplicationDto.Hire input) {
        return ApiResponse.ok(applications.decide(actor, applicationId, input));
    }

    @PostMapping("/shifts/{shiftId}/waitlist")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<ApplicationDto.Application> waitlist(@AuthenticationPrincipal SessionPrincipal actor,
            @PathVariable String shiftId, @Valid @RequestBody(required = false) ApplicationDto.Note input) {
        return ApiResponse.ok(applications.waitlist(actor, shiftId, input));
    }

    @PostMapping("/employer/shifts/{shiftId}/invitations")
    public ApiResponse<List<BatchItem<ApplicationDto.Invitation>>> invite(@AuthenticationPrincipal SessionPrincipal actor,
            @PathVariable String shiftId, @Valid @RequestBody ApplicationDto.Invite input) {
        return ApiResponse.ok(applications.invite(actor, shiftId, input));
    }

    @GetMapping("/me/invitations")
    public ApiResponse<PageResponse<ApplicationDto.Invitation>> studentInvitations(@AuthenticationPrincipal SessionPrincipal actor,
            @Valid @ParameterObject @ModelAttribute ApplicationQuery query) {
        return ApiResponse.ok(applications.invitations(actor, query, true));
    }

    @GetMapping("/employer/invitations")
    public ApiResponse<PageResponse<ApplicationDto.Invitation>> employerInvitations(@AuthenticationPrincipal SessionPrincipal actor,
            @Valid @ParameterObject @ModelAttribute ApplicationQuery query) {
        return ApiResponse.ok(applications.invitations(actor, query, false));
    }

    @PostMapping("/invitations/{invitationId}/respond")
    public ApiResponse<ApplicationDto.InvitationResult> respondInvitation(@AuthenticationPrincipal SessionPrincipal actor,
            @PathVariable String invitationId, @Valid @RequestBody ApplicationDto.Respond input) {
        return ApiResponse.ok(applications.respond(actor, invitationId, input));
    }

    @PostMapping("/me/assignments/{assignmentId}/leave-requests")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<ApplicationDto.LeaveRequest> leave(@AuthenticationPrincipal SessionPrincipal actor,
            @PathVariable String assignmentId, @Valid @RequestBody ApplicationDto.Leave input) {
        return ApiResponse.ok(placements.leave(actor, assignmentId, input));
    }

    @GetMapping("/employer/leave-requests")
    public ApiResponse<PageResponse<ApplicationDto.LeaveRequest>> leaves(@AuthenticationPrincipal SessionPrincipal actor,
            @Valid @ParameterObject @ModelAttribute ApplicationQuery query) {
        return ApiResponse.ok(placements.leaves(actor, query));
    }

    @PostMapping("/employer/leave-requests/{requestId}/review")
    public ApiResponse<ApplicationDto.LeaveRequest> reviewLeave(@AuthenticationPrincipal SessionPrincipal actor,
            @PathVariable String requestId, @Valid @RequestBody ApplicationDto.ReviewLeave input) {
        return ApiResponse.ok(placements.reviewLeave(actor, requestId, input));
    }

    @PostMapping("/employer/assignments/{assignmentId}/shift-change-requests")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<ApplicationDto.ShiftChange> change(@AuthenticationPrincipal SessionPrincipal actor,
            @PathVariable String assignmentId, @Valid @RequestBody ApplicationDto.Change input) {
        return ApiResponse.ok(placements.propose(actor, assignmentId, input));
    }

    @GetMapping("/employer/shift-change-requests")
    public ApiResponse<PageResponse<ApplicationDto.ShiftChange>> employerChanges(@AuthenticationPrincipal SessionPrincipal actor,
            @Valid @ParameterObject @ModelAttribute ApplicationQuery query) {
        return ApiResponse.ok(placements.changes(actor, query, false));
    }

    @GetMapping("/me/shift-change-requests")
    public ApiResponse<PageResponse<ApplicationDto.ShiftChange>> studentChanges(@AuthenticationPrincipal SessionPrincipal actor,
            @Valid @ParameterObject @ModelAttribute ApplicationQuery query) {
        return ApiResponse.ok(placements.changes(actor, query, true));
    }

    @PostMapping("/shift-change-requests/{requestId}/respond")
    public ApiResponse<ApplicationDto.ShiftChangeResult> respondChange(@AuthenticationPrincipal SessionPrincipal actor,
            @PathVariable String requestId, @Valid @RequestBody ApplicationDto.Respond input) {
        return ApiResponse.ok(placements.respond(actor, requestId, input));
    }

    @PostMapping("/employer/shifts/{shiftId}/cancel")
    public ApiResponse<RecruitmentDto.Shift> cancelShift(@AuthenticationPrincipal SessionPrincipal actor,
            @PathVariable String shiftId, @Valid @RequestBody ApplicationDto.Leave input) {
        return ApiResponse.ok(placements.cancelShift(actor, shiftId, input));
    }
}
