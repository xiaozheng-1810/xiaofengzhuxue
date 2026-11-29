package com.xiaofengzhuxue.recruitment.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.xiaofengzhuxue.common.api.ApiResponse;
import com.xiaofengzhuxue.common.api.PageResponse;
import com.xiaofengzhuxue.identity.service.SessionPrincipal;
import com.xiaofengzhuxue.recruitment.dto.RecruitmentDto;
import com.xiaofengzhuxue.recruitment.dto.LocationDto;
import com.xiaofengzhuxue.recruitment.dto.RecruitmentQuery;
import com.xiaofengzhuxue.recruitment.service.JobPostService;
import jakarta.validation.Valid;
import java.util.List;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class JobPostController {
    private final JobPostService service;

    public JobPostController(JobPostService service) { this.service = service; }

    @GetMapping("/posts")
    public ApiResponse<PageResponse<RecruitmentDto.PublicPost>> publicList(@Valid @ParameterObject @ModelAttribute RecruitmentQuery query) {
        return ApiResponse.ok(service.publicList(query));
    }

    @GetMapping("/posts/{postId}")
    public ApiResponse<RecruitmentDto.PublicPost> publicDetail(@PathVariable String postId) {
        return ApiResponse.ok(service.publicDetail(postId));
    }

    @GetMapping("/posts/locations")
    public ApiResponse<List<LocationDto.Location>> publicLocations() {
        return ApiResponse.ok(service.publicLocations());
    }

    @GetMapping("/employer/posts")
    public ApiResponse<PageResponse<RecruitmentDto.Post>> employerPosts(@AuthenticationPrincipal SessionPrincipal actor,
            @Valid @ParameterObject @ModelAttribute RecruitmentQuery query) {
        return ApiResponse.ok(service.list(actor, query));
    }

    @GetMapping("/employer/posts/{postId}")
    public ApiResponse<RecruitmentDto.Post> employerPost(@AuthenticationPrincipal SessionPrincipal actor, @PathVariable String postId) {
        return ApiResponse.ok(service.detail(actor, postId));
    }

    @PostMapping("/employer/posts")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<RecruitmentDto.Post> create(@AuthenticationPrincipal SessionPrincipal actor,
                                                 @RequestBody @Valid RecruitmentDto.PostInput input) {
        return ApiResponse.ok(service.create(actor, input));
    }

    @PatchMapping("/employer/posts/{postId}")
    public ApiResponse<RecruitmentDto.Post> update(@AuthenticationPrincipal SessionPrincipal actor,
                                                   @PathVariable String postId, @RequestBody JsonNode input) {
        return ApiResponse.ok(service.update(actor, postId, input));
    }

    @PostMapping("/posts/{postId}/submit")
    public ApiResponse<RecruitmentDto.Review> submit(@AuthenticationPrincipal SessionPrincipal actor, @PathVariable String postId) {
        return ApiResponse.ok(service.submit(actor, postId));
    }

    @PostMapping("/employer/posts/{postId}/unpublish")
    public ApiResponse<RecruitmentDto.Post> unpublish(@AuthenticationPrincipal SessionPrincipal actor, @PathVariable String postId) {
        return ApiResponse.ok(service.publication(actor, postId, false));
    }

    @PostMapping("/employer/posts/{postId}/republish")
    public ApiResponse<RecruitmentDto.Post> republish(@AuthenticationPrincipal SessionPrincipal actor, @PathVariable String postId) {
        return ApiResponse.ok(service.publication(actor, postId, true));
    }

    @GetMapping("/post-reviews")
    public ApiResponse<PageResponse<RecruitmentDto.Review>> reviews(@AuthenticationPrincipal SessionPrincipal actor,
            @Valid @ParameterObject @ModelAttribute RecruitmentQuery query) {
        return ApiResponse.ok(service.reviews(actor, query));
    }

    @GetMapping("/post-reviews/{reviewId}")
    public ApiResponse<RecruitmentDto.Review> review(@AuthenticationPrincipal SessionPrincipal actor, @PathVariable String reviewId) {
        return ApiResponse.ok(service.review(actor, reviewId));
    }

    @PostMapping("/post-reviews/{reviewId}/decision")
    public ApiResponse<RecruitmentDto.Review> decide(@AuthenticationPrincipal SessionPrincipal actor, @PathVariable String reviewId,
                                                   @RequestBody @Valid RecruitmentDto.ReviewInput input) {
        return ApiResponse.ok(service.decide(actor, reviewId, input));
    }

    @PostMapping("/employer/posts/{postId}/shifts/batch-create")
    public ApiResponse<List<RecruitmentDto.Shift>> addShifts(@AuthenticationPrincipal SessionPrincipal actor,
            @PathVariable String postId, @Valid @RequestBody RecruitmentDto.ShiftBatch input) {
        return ApiResponse.ok(service.addShifts(actor, postId, input));
    }

    @GetMapping("/employer/shifts")
    public ApiResponse<PageResponse<RecruitmentDto.Shift>> shifts(@AuthenticationPrincipal SessionPrincipal actor,
            @Valid @ParameterObject @ModelAttribute RecruitmentQuery query) {
        return ApiResponse.ok(service.shifts(actor, query));
    }
}
