package com.xiaofengzhuxue.workhour.controller;

import com.xiaofengzhuxue.common.api.ApiResponse;
import com.xiaofengzhuxue.common.api.BatchItem;
import com.xiaofengzhuxue.common.api.PageResponse;
import com.xiaofengzhuxue.identity.service.SessionPrincipal;
import com.xiaofengzhuxue.workhour.dto.OvertimeDto;
import com.xiaofengzhuxue.workhour.dto.WorkDto;
import com.xiaofengzhuxue.workhour.dto.WorkQuery;
import com.xiaofengzhuxue.workhour.service.OvertimeService;
import com.xiaofengzhuxue.workhour.service.WorkHourService;
import jakarta.validation.Valid;
import java.util.List;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class WorkHourController {
    private final WorkHourService work;
    private final OvertimeService overtime;

    public WorkHourController(WorkHourService work, OvertimeService overtime) {
        this.work = work;
        this.overtime = overtime;
    }

    @GetMapping("/me/work-hours")
    public ApiResponse<PageResponse<WorkDto.WorkHours>> myWork(@AuthenticationPrincipal SessionPrincipal actor,
            @Valid @ParameterObject @ModelAttribute WorkQuery query) {
        return ApiResponse.ok(work.list(actor, query, "STUDENT"));
    }

    @GetMapping("/me/work-hours/confirmed-summary")
    public ApiResponse<WorkDto.ConfirmedSummary> confirmedSummary(@AuthenticationPrincipal SessionPrincipal actor,
            @RequestParam(required = false) String month) {
        return ApiResponse.ok(work.confirmedSummary(actor, month));
    }

    @GetMapping("/employer/work-hours")
    public ApiResponse<PageResponse<WorkDto.WorkHours>> unitWork(@AuthenticationPrincipal SessionPrincipal actor,
            @Valid @ParameterObject @ModelAttribute WorkQuery query) {
        return ApiResponse.ok(work.list(actor, query, "EMPLOYER"));
    }

    @GetMapping("/center/work-hours")
    public ApiResponse<PageResponse<WorkDto.WorkHours>> centerWork(@AuthenticationPrincipal SessionPrincipal actor,
            @Valid @ParameterObject @ModelAttribute WorkQuery query) {
        return ApiResponse.ok(work.list(actor, query, "CENTER"));
    }

    @GetMapping("/work-hours/{workHoursId}")
    public ApiResponse<WorkDto.WorkHours> detail(@AuthenticationPrincipal SessionPrincipal actor,
            @PathVariable String workHoursId, @RequestParam(required=false) String revisionId) {
        return ApiResponse.ok(work.detail(actor, workHoursId, revisionId));
    }

    @PostMapping("/work-hours/{workHoursId}/extra-requests")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<WorkDto.Extra> extra(@AuthenticationPrincipal SessionPrincipal actor,
            @PathVariable String workHoursId, @Valid @RequestBody WorkDto.ExtraRequest input) {
        return ApiResponse.ok(work.addExtra(actor, workHoursId, input));
    }

    @PostMapping("/work-hours/{workHoursId}/confirm")
    public ApiResponse<WorkDto.WorkHours> confirm(@AuthenticationPrincipal SessionPrincipal actor,
            @PathVariable String workHoursId) {
        return ApiResponse.ok(work.confirm(actor, workHoursId));
    }

    @PostMapping("/work-hours/{workHoursId}/disputes")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<WorkDto.Dispute> dispute(@AuthenticationPrincipal SessionPrincipal actor,
            @PathVariable String workHoursId, @Valid @RequestBody WorkDto.Reason input) {
        return ApiResponse.ok(work.dispute(actor, workHoursId, input));
    }

    @PostMapping("/work-hours/{workHoursId}/disputes/{disputeId}/resolve")
    public ApiResponse<WorkDto.WorkHours> resolve(@AuthenticationPrincipal SessionPrincipal actor,
            @PathVariable String workHoursId, @PathVariable String disputeId, @Valid @RequestBody WorkDto.Resolve input) {
        return ApiResponse.ok(work.resolve(actor, workHoursId, disputeId, input));
    }

    @PostMapping("/work-hours/{workHoursId}/audit")
    public ApiResponse<WorkDto.WorkHours> audit(@AuthenticationPrincipal SessionPrincipal actor,
            @PathVariable String workHoursId, @Valid @RequestBody WorkDto.UnitAudit input) {
        return ApiResponse.ok(work.audit(actor, workHoursId, input));
    }

    @PostMapping("/center/work-hours/batch-review")
    public ApiResponse<List<BatchItem<WorkDto.WorkHours>>> review(@AuthenticationPrincipal SessionPrincipal actor,
            @Valid @RequestBody WorkDto.CenterBatch input) {
        return ApiResponse.ok(work.centerReview(actor, input));
    }

    @PostMapping("/center/work-hours/{workHoursId}/correction-revisions")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<WorkDto.WorkHours> correction(@AuthenticationPrincipal SessionPrincipal actor,
            @PathVariable String workHoursId, @Valid @RequestBody WorkDto.Correction input) {
        return ApiResponse.ok(work.correct(actor, workHoursId, input));
    }

    @GetMapping("/employer/overtime-cases")
    public ApiResponse<PageResponse<OvertimeDto.Case>> unitOvertime(@AuthenticationPrincipal SessionPrincipal actor,
            @Valid @ParameterObject @ModelAttribute WorkQuery query) {
        return ApiResponse.ok(overtime.list(actor, query, false));
    }

    @GetMapping("/employer/overtime-cases/{caseId}")
    public ApiResponse<OvertimeDto.Case> caseDetail(@AuthenticationPrincipal SessionPrincipal actor,
            @PathVariable String caseId) {
        return ApiResponse.ok(overtime.detail(actor, caseId));
    }

    @PostMapping("/employer/overtime-cases/{caseId}/submit")
    public ApiResponse<OvertimeDto.Case> submitOvertime(@AuthenticationPrincipal SessionPrincipal actor,
            @PathVariable String caseId, @Valid @RequestBody OvertimeDto.Submit input) {
        return ApiResponse.ok(overtime.submit(actor, caseId, input));
    }

    @GetMapping("/center/overtime-cases")
    public ApiResponse<PageResponse<OvertimeDto.Case>> centerOvertime(@AuthenticationPrincipal SessionPrincipal actor,
            @Valid @ParameterObject @ModelAttribute WorkQuery query) {
        return ApiResponse.ok(overtime.list(actor, query, true));
    }
}
