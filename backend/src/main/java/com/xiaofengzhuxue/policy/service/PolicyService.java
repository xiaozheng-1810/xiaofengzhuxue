package com.xiaofengzhuxue.policy.service;

import com.xiaofengzhuxue.common.api.PageQuery;
import com.xiaofengzhuxue.common.api.PageResponse;
import com.xiaofengzhuxue.identity.service.SessionPrincipal;
import com.xiaofengzhuxue.policy.dto.PolicyDto;
import java.net.URI;
import org.springframework.core.io.Resource;
import org.springframework.web.multipart.MultipartFile;

public interface PolicyService {
    PageResponse<PolicyDto.Document> available(PageQuery page, String keyword);
    Original original(String id);
    PolicyDto.Chunk source(String chunkId);
    PageResponse<PolicyDto.Document> list(SessionPrincipal actor, PageQuery page, PolicyDto.Status status, String keyword);
    PolicyDto.Document create(SessionPrincipal actor, PolicyDto.Input input, MultipartFile file);
    PolicyDto.Document update(SessionPrincipal actor, String id, PolicyDto.Update input);
    PageResponse<PolicyDto.Chunk> chunks(SessionPrincipal actor, String id, PageQuery page);

    record Original(Resource file, String filename, String media, URI redirect) {}
}
