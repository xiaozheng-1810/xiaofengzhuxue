package com.xiaofengzhuxue.dictionary.service.impl;

import com.xiaofengzhuxue.audit.service.OperationAudit;
import com.xiaofengzhuxue.common.api.ApiException;
import com.xiaofengzhuxue.common.api.PageResponse;
import com.xiaofengzhuxue.dictionary.dto.CreateDictionaryItem;
import com.xiaofengzhuxue.dictionary.dto.DictionaryItemResponse;
import com.xiaofengzhuxue.dictionary.dto.DictionaryQuery;
import com.xiaofengzhuxue.dictionary.dto.UpdateDictionaryItem;
import com.xiaofengzhuxue.dictionary.entity.DictionaryItem;
import com.xiaofengzhuxue.dictionary.mapper.DictionaryItemMapper;
import com.xiaofengzhuxue.dictionary.service.DictionaryService;
import com.xiaofengzhuxue.identity.service.SessionPrincipal;
import java.util.List;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DictionaryServiceImpl implements DictionaryService {
    private static final String COLLEGE = "COLLEGE";
    private static final String CREATE = "DICTIONARY_ITEM_CREATE";
    private static final String UPDATE = "DICTIONARY_ITEM_UPDATE";

    private final DictionaryItemMapper mapper;
    private final OperationAudit audit;

    public DictionaryServiceImpl(DictionaryItemMapper mapper, OperationAudit audit) {
        this.mapper = mapper;
        this.audit = audit;
    }

    @Override
    public List<DictionaryItemResponse> listActiveColleges() {
        return activeOptions(COLLEGE);
    }

    @Override
    public List<DictionaryItemResponse> listActiveUnitTypes() {
        return activeOptions("UNIT_TYPE");
    }

    @Override
    public List<DictionaryItemResponse> listActivePostCategories() {
        return activeOptions("POST_CATEGORY");
    }

    private List<DictionaryItemResponse> activeOptions(String group) {
        return mapper.listActive(group).stream().map(DictionaryServiceImpl::response).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<DictionaryItemResponse> listColleges(SessionPrincipal actor, DictionaryQuery query) {
        return listGroup(actor, "colleges", query);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<DictionaryItemResponse> listGroup(SessionPrincipal actor, String type, DictionaryQuery query) {
        actor.requireAdminPermission("dictionary.read");
        String group = group(type);
        String status = query.getActive() == null ? null : status(query.getActive());
        String queryText = query.getKeyword();
        String keyword = queryText == null || queryText.isBlank() ? null
                : queryText.strip().replace("!", "!!").replace("%", "!%").replace("_", "!_");
        long total = mapper.countItems(group, status, keyword);
        List<DictionaryItemResponse> items = query.offset() >= total ? List.of()
                : mapper.listItems(group, status, keyword, query.getPageSize(), query.offset()).stream()
                        .map(DictionaryServiceImpl::response).toList();
        return new PageResponse<>(items, query.getPage(), query.getPageSize(), total);
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public DictionaryItemResponse createCollege(SessionPrincipal actor, CreateDictionaryItem request) {
        return createItem(actor, "colleges", request);
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public DictionaryItemResponse createItem(SessionPrincipal actor, String type, CreateDictionaryItem request) {
        String group = group(type);
        try {
            actor.requireAdminPermission("dictionary.write");
            if ("UNIT_TYPE".equals(group) && !List.of("SCHOOL_DEPARTMENT", "CAMPUS_MERCHANT").contains(request.code().strip())) {
                throw ApiException.invalid("code", "请选择首版约定的单位类型编码");
            }
            var item = new DictionaryItem(group, request.code().strip(), request.name().strip());
            insert(item);
            audit.success(actor, CREATE, group, item.getId());
            return response(item);
        } catch (RuntimeException failure) {
            audit.failureOnRollback(actor, CREATE, group, null, failure);
            throw failure;
        }
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public DictionaryItemResponse updateCollege(SessionPrincipal actor, String itemId, UpdateDictionaryItem changes) {
        return updateItem(actor, "colleges", itemId, changes);
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public DictionaryItemResponse updateItem(SessionPrincipal actor, String type, String itemId, UpdateDictionaryItem changes) {
        String group = group(type);
        Long targetId = null;
        try {
            actor.requireAdminPermission("dictionary.write");
            var item = mapper.lockItem(group, parseItemId(itemId));
            if (item == null) {
                throw ApiException.notFound();
            }
            targetId = item.getId();
            validate(changes);
            String name = changes.getName() == null ? item.getLabel() : changes.getName().strip();
            String status = changes.getActive() == null ? item.getStatus() : status(changes.getActive());
            if ((!name.equals(item.getLabel()) || !status.equals(item.getStatus()))
                    && mapper.updateItem(group, targetId, name, status) != 1) {
                throw ApiException.notFound();
            }
            audit.success(actor, UPDATE, group, targetId);
            return new DictionaryItemResponse(itemId, item.getItemCode(), name, DictionaryItem.ACTIVE.equals(status));
        } catch (RuntimeException failure) {
            audit.failureOnRollback(actor, UPDATE, group, targetId, failure);
            throw failure;
        }
    }

    private void insert(DictionaryItem item) {
        try {
            mapper.insert(item);
        } catch (DuplicateKeyException conflict) {
            throw new ApiException(HttpStatus.CONFLICT, "ALREADY_EXISTS",
                    COLLEGE.equals(item.getDictCode()) ? "学院编码已存在" : "字典编码已存在");
        }
    }

    private static void validate(UpdateDictionaryItem changes) {
        if (changes.getName() == null && changes.getActive() == null) {
            throw ApiException.invalid("body", "请提供要修改的学院名称或状态");
        }
        if (changes.getName() != null && changes.getName().isBlank()) {
            throw ApiException.invalid("name", "请输入学院名称");
        }
    }

    private static long parseItemId(String itemId) {
        if (!itemId.matches("[1-9][0-9]{0,18}")) {
            throw ApiException.notFound();
        }
        try {
            return Long.parseLong(itemId);
        } catch (NumberFormatException invalid) {
            throw ApiException.notFound();
        }
    }

    private static String status(boolean active) {
        return active ? DictionaryItem.ACTIVE : DictionaryItem.DISABLED;
    }

    private static String group(String type) {
        return switch (type) {
            case "colleges" -> COLLEGE;
            case "post-categories" -> "POST_CATEGORY";
            case "unit-types" -> "UNIT_TYPE";
            default -> throw ApiException.notFound();
        };
    }

    private static DictionaryItemResponse response(DictionaryItem item) {
        return new DictionaryItemResponse(item.getId().toString(), item.getItemCode(), item.getLabel(),
                DictionaryItem.ACTIVE.equals(item.getStatus()));
    }
}
