package com.xiaofengzhuxue.dictionary.controller;

import com.xiaofengzhuxue.common.api.ApiResponse;
import com.xiaofengzhuxue.common.api.PageResponse;
import com.xiaofengzhuxue.dictionary.dto.CreateDictionaryItem;
import com.xiaofengzhuxue.dictionary.dto.DictionaryItemResponse;
import com.xiaofengzhuxue.dictionary.dto.DictionaryQuery;
import com.xiaofengzhuxue.dictionary.dto.UpdateDictionaryItem;
import com.xiaofengzhuxue.dictionary.service.DictionaryService;
import com.xiaofengzhuxue.identity.service.SessionPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import java.util.List;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(path = "/api", produces = MediaType.APPLICATION_JSON_VALUE)
public class DictionaryController {
    private final DictionaryService dictionaries;

    public DictionaryController(DictionaryService dictionaries) {
        this.dictionaries = dictionaries;
    }

    @GetMapping("/dictionaries/colleges")
    @Operation(summary = "获取启用的学院", description = "可匿名访问")
    public ApiResponse<List<DictionaryItemResponse>> activeColleges() {
        return ApiResponse.ok(dictionaries.listActiveColleges());
    }

    @GetMapping("/dictionaries/unit-types")
    @Operation(summary = "获取启用的用工单位类型")
    public ApiResponse<List<DictionaryItemResponse>> activeUnitTypes() {
        return ApiResponse.ok(dictionaries.listActiveUnitTypes());
    }

    @GetMapping("/dictionaries/post-categories")
    @Operation(summary = "获取启用的岗位类别")
    public ApiResponse<List<DictionaryItemResponse>> activePostCategories() {
        return ApiResponse.ok(dictionaries.listActivePostCategories());
    }

    @GetMapping("/admin/dictionaries/{dictType:post-categories|unit-types}")
    public ApiResponse<PageResponse<DictionaryItemResponse>> group(@AuthenticationPrincipal SessionPrincipal actor,
            @PathVariable String dictType, @Valid @ParameterObject @ModelAttribute DictionaryQuery query) {
        return ApiResponse.ok(dictionaries.listGroup(actor, dictType, query));
    }

    @PostMapping(path = "/admin/dictionaries/{dictType:post-categories|unit-types}", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<DictionaryItemResponse> createItem(@AuthenticationPrincipal SessionPrincipal actor,
            @PathVariable String dictType, @Valid @RequestBody CreateDictionaryItem request) {
        return ApiResponse.ok(dictionaries.createItem(actor, dictType, request));
    }

    @PatchMapping(path = "/admin/dictionaries/{dictType:post-categories|unit-types}/{itemId}", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ApiResponse<DictionaryItemResponse> updateItem(@AuthenticationPrincipal SessionPrincipal actor,
            @PathVariable String dictType, @PathVariable String itemId, @Valid @RequestBody UpdateDictionaryItem request) {
        return ApiResponse.ok(dictionaries.updateItem(actor, dictType, itemId, request));
    }

    @GetMapping("/admin/dictionaries/colleges")
    @Operation(summary = "分页查询学院", description = "需要系统管理员角色和查询基础数据权限")
    public ApiResponse<PageResponse<DictionaryItemResponse>> colleges(@AuthenticationPrincipal SessionPrincipal actor,
                                                                      @Valid @ParameterObject @ModelAttribute DictionaryQuery query) {
        return ApiResponse.ok(dictionaries.listColleges(actor, query));
    }

    @PostMapping(path = "/admin/dictionaries/colleges", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "新增学院", description = "需要系统管理员维护权限和 X-CSRF-TOKEN")
    public ApiResponse<DictionaryItemResponse> create(@AuthenticationPrincipal SessionPrincipal actor,
                                                      @Valid @RequestBody CreateDictionaryItem request) {
        return ApiResponse.ok(dictionaries.createCollege(actor, request));
    }

    @PatchMapping(path = "/admin/dictionaries/colleges/{itemId}", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "修改学院名称或状态", description = "需要系统管理员维护权限和 X-CSRF-TOKEN")
    public ApiResponse<DictionaryItemResponse> update(@AuthenticationPrincipal SessionPrincipal actor,
                                                      @PathVariable String itemId,
                                                      @Valid @RequestBody UpdateDictionaryItem request) {
        return ApiResponse.ok(dictionaries.updateCollege(actor, itemId, request));
    }
}
