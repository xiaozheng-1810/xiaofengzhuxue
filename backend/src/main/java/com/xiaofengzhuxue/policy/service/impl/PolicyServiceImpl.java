package com.xiaofengzhuxue.policy.service.impl;

import com.xiaofengzhuxue.audit.service.OperationAudit;
import com.xiaofengzhuxue.common.api.ApiException;
import com.xiaofengzhuxue.common.api.PageQuery;
import com.xiaofengzhuxue.common.api.PageResponse;
import com.xiaofengzhuxue.common.api.WireValues;
import com.xiaofengzhuxue.identity.service.SessionPrincipal;
import com.xiaofengzhuxue.policy.dto.PolicyDto;
import com.xiaofengzhuxue.policy.dto.PolicyDto.Status;
import com.xiaofengzhuxue.policy.entity.PolicyRows.TextChunk;
import com.xiaofengzhuxue.policy.entity.PolicyRows.Version;
import com.xiaofengzhuxue.policy.mapper.PolicyMapper;
import com.xiaofengzhuxue.policy.service.PolicyService;
import com.xiaofengzhuxue.policy.service.PolicyStorage;
import com.xiaofengzhuxue.policy.service.PolicyText;
import java.net.URI;
import java.time.Clock;
import java.time.LocalDate;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

@Service
public class PolicyServiceImpl implements PolicyService {
    private final PolicyMapper mapper;
    private final PolicyStorage storage;
    private final OperationAudit audit;
    private final Clock clock;

    public PolicyServiceImpl(PolicyMapper mapper, PolicyStorage storage, OperationAudit audit, Clock clock) {
        this.mapper = mapper;
        this.storage = storage;
        this.audit = audit;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<PolicyDto.Document> available(PageQuery page, String keyword) {
        return documents(page, today(), null, keyword);
    }

    @Override
    @Transactional(readOnly = true)
    public Original original(String id) {
        var selected = required(mapper.visible(WireValues.id(id), today()));
        if (selected.fileId() == null) return new Original(null, null, null, publicUrl(selected.sourceUrl()));
        var file = required(mapper.original(selected.fileId()));
        return new Original(storage.resource(file.storageKey()), file.originalName(), file.contentType(), null);
    }

    @Override
    @Transactional(readOnly = true)
    public PolicyDto.Chunk source(String chunkId) {
        var chunk = required(mapper.chunk(WireValues.id(chunkId)));
        return chunk(required(mapper.visible(chunk.documentVersionId(), today())), chunk);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<PolicyDto.Document> list(SessionPrincipal actor, PageQuery page, Status status, String keyword) {
        authorize(actor);
        return documents(page, null, status, keyword);
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public PolicyDto.Document create(SessionPrincipal actor, PolicyDto.Input input, MultipartFile file) {
        authorize(actor);
        URI url = input.originalUrl() == null || input.originalUrl().isBlank() ? null : publicUrl(input.originalUrl());
        if (url == null && file == null) throw ApiException.invalid("file", "请上传原文或填写公开链接");
        var upload = file == null ? null : PolicyText.read(input.documentType(), file);
        mapper.ensureDocument(input.policyCode(), input.title().strip());
        long document = mapper.lockByCode(input.policyCode());
        Long stored = upload == null ? null : storage.save(upload, actor.accountId());
        try {
            mapper.create(document, input.version().strip(), input.title().strip(), input.documentType(),
                    input.effectiveDate(), stored, url == null ? null : url.toString());
        } catch (DuplicateKeyException failure) {
            throw ApiException.duplicate("该制度版本已存在");
        }
        long version = mapper.inserted();
        if (upload != null) {
            var chunks = upload.chunks();
            for (int from = 0; from < chunks.size(); from += 128) {
                mapper.addChunks(version, chunks.subList(from, Math.min(from + 128, chunks.size())));
            }
        }
        audit.success(actor, "POLICY_CREATE", "POLICY_VERSION", version);
        return document(required(mapper.version(version)), true);
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public PolicyDto.Document update(SessionPrincipal actor, String id, PolicyDto.Update input) {
        authorize(actor);
        long versionId = WireValues.id(id);
        mapper.lockDocument(required(mapper.version(versionId)).documentId());
        var current = required(mapper.version(versionId));
        LocalDate effective = input.effectiveDate() == null ? current.effectiveOn() : input.effectiveDate();
        Status target = input.status() == null ? current.status() : input.status();
        if (effective.equals(current.effectiveOn()) && target == current.status()) return document(current, true);
        if (current.status() != Status.DRAFT && (target != Status.RETIRED || !effective.equals(current.effectiveOn()))) {
            throw ApiException.conflict("已发布制度可下线，日期调整请创建新版本");
        }
        if (target == Status.ACTIVE) {
            var previous = mapper.latestActive(current.documentId());
            if (previous != null) {
                if (effective.isBefore(previous.effectiveOn())) throw ApiException.conflict("新版生效日不能早于上一版");
                if (effective.equals(previous.effectiveOn())) mapper.retire(previous.id());
                else if (previous.expiresOn() == null) mapper.close(previous.id(), effective);
                else if (effective.isBefore(previous.expiresOn())) throw ApiException.conflict("生效期间与现有版本重叠");
            }
            mapper.publish(versionId, effective, actor.accountId());
        } else if (target == Status.RETIRED) {
            if (!effective.equals(current.effectiveOn())) throw ApiException.invalid("effectiveDate", "下线时保留原生效日期");
            mapper.retire(versionId);
        } else {
            mapper.changeDraftDate(versionId, effective);
        }
        audit.success(actor, "POLICY_UPDATE", "POLICY_VERSION", versionId);
        return document(required(mapper.version(versionId)), true);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<PolicyDto.Chunk> chunks(SessionPrincipal actor, String id, PageQuery page) {
        authorize(actor);
        var version = required(mapper.version(WireValues.id(id)));
        var items = mapper.chunks(version.id(), page.getPageSize(), page.offset()).stream()
                .map(item -> chunk(version, item)).toList();
        return new PageResponse<>(items, page.getPage(), page.getPageSize(), mapper.countChunks(version.id()));
    }

    private PageResponse<PolicyDto.Document> documents(PageQuery page, LocalDate day, Status status, String keyword) {
        String search = keyword == null || keyword.isBlank() ? null : keyword.strip();
        var items = mapper.list(day, status, search, page.getPageSize(), page.offset()).stream()
                .map(row -> document(row, day == null)).toList();
        return new PageResponse<>(items, page.getPage(), page.getPageSize(), mapper.count(day, status, search));
    }

    private static void authorize(SessionPrincipal actor) {
        actor.requirePermission("CENTER", "center.knowledge", "CAMPUS");
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(WireValues.BUSINESS_ZONE));
    }

    private static URI publicUrl(String value) {
        try {
            URI url = URI.create(value.strip());
            if ("https".equalsIgnoreCase(url.getScheme()) && url.getHost() != null && url.getUserInfo() == null) return url;
        } catch (IllegalArgumentException ignored) {
            // Unparseable URLs use the same request validation response.
        }
        throw ApiException.invalid("originalUrl", "请输入有效的 HTTPS 原文链接");
    }

    private static PolicyDto.Document document(Version row, boolean management) {
        return new PolicyDto.Document(Long.toString(row.id()), row.policyCode(), row.title(), row.versionLabel(),
                row.documentType(), row.effectiveOn(), row.status(), originalPath(row), management ? row.sourceUrl() : null);
    }

    private static PolicyDto.Chunk chunk(Version row, TextChunk chunk) {
        return new PolicyDto.Chunk(Long.toString(chunk.id()), Long.toString(row.id()), row.title(), row.versionLabel(),
                chunk.clauseNo(), row.effectiveOn(), row.documentType(), chunk.content(), originalPath(row));
    }

    private static String originalPath(Version row) {
        return "/api/help/documents/" + row.id() + "/original";
    }

    private static <T> T required(T value) {
        if (value == null) throw ApiException.notFound();
        return value;
    }
}
