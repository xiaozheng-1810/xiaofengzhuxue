package com.xiaofengzhuxue.dictionary.service;

import com.xiaofengzhuxue.common.api.PageResponse;
import com.xiaofengzhuxue.dictionary.dto.CreateDictionaryItem;
import com.xiaofengzhuxue.dictionary.dto.DictionaryItemResponse;
import com.xiaofengzhuxue.dictionary.dto.DictionaryQuery;
import com.xiaofengzhuxue.dictionary.dto.UpdateDictionaryItem;
import com.xiaofengzhuxue.identity.service.SessionPrincipal;
import java.util.List;

public interface DictionaryService {
    List<DictionaryItemResponse> listActiveColleges();
    List<DictionaryItemResponse> listActiveUnitTypes();
    List<DictionaryItemResponse> listActivePostCategories();
    PageResponse<DictionaryItemResponse> listColleges(SessionPrincipal actor, DictionaryQuery query);
    DictionaryItemResponse createCollege(SessionPrincipal actor, CreateDictionaryItem item);
    DictionaryItemResponse updateCollege(SessionPrincipal actor, String itemId, UpdateDictionaryItem changes);
    PageResponse<DictionaryItemResponse> listGroup(SessionPrincipal actor, String type, DictionaryQuery query);
    DictionaryItemResponse createItem(SessionPrincipal actor, String type, CreateDictionaryItem item);
    DictionaryItemResponse updateItem(SessionPrincipal actor, String type, String itemId, UpdateDictionaryItem changes);
}
