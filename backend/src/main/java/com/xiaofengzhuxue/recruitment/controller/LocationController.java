package com.xiaofengzhuxue.recruitment.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.xiaofengzhuxue.common.api.ApiResponse;
import com.xiaofengzhuxue.common.api.PageResponse;
import com.xiaofengzhuxue.dictionary.dto.DictionaryQuery;
import com.xiaofengzhuxue.identity.service.SessionPrincipal;
import com.xiaofengzhuxue.recruitment.dto.LocationDto;
import com.xiaofengzhuxue.recruitment.service.LocationService;
import jakarta.validation.Valid;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class LocationController {
    private final LocationService locations;

    public LocationController(LocationService locations) { this.locations = locations; }

    @GetMapping("/admin/dictionaries/locations")
    public ApiResponse<PageResponse<LocationDto.Item>> locations(@AuthenticationPrincipal SessionPrincipal actor,
            @Valid @ParameterObject @ModelAttribute DictionaryQuery query) {
        return ApiResponse.ok(locations.adminList(actor, query));
    }

    @PostMapping("/admin/dictionaries/locations")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<LocationDto.Item> create(@AuthenticationPrincipal SessionPrincipal actor,
                                               @Valid @RequestBody LocationDto.Create input) {
        return ApiResponse.ok(locations.create(actor, input));
    }

    @PatchMapping("/admin/dictionaries/locations/{itemId}")
    public ApiResponse<LocationDto.Item> update(@AuthenticationPrincipal SessionPrincipal actor,
                                               @PathVariable String itemId, @RequestBody JsonNode changes) {
        return ApiResponse.ok(locations.update(actor, itemId, changes));
    }

    @GetMapping("/employer/locations")
    public ApiResponse<PageResponse<LocationDto.Location>> available(@AuthenticationPrincipal SessionPrincipal actor,
            @Valid @ParameterObject @ModelAttribute DictionaryQuery query) {
        return ApiResponse.ok(locations.employerList(actor, query));
    }

    @GetMapping(path = "/employer/locations/{locationId}/qr-code", produces = MediaType.IMAGE_PNG_VALUE)
    public byte[] qr(@AuthenticationPrincipal SessionPrincipal actor, @PathVariable String locationId) {
        return locations.qr(actor, locationId);
    }
}
