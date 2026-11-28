package com.xiaofengzhuxue.audit.service;

import com.xiaofengzhuxue.audit.dto.AuditLogResponse;
import com.xiaofengzhuxue.audit.dto.AuditQuery;
import com.xiaofengzhuxue.audit.mapper.OperationLogMapper;
import com.xiaofengzhuxue.common.api.ApiException;
import com.xiaofengzhuxue.common.api.PageResponse;
import com.xiaofengzhuxue.common.web.WebConfiguration;
import com.xiaofengzhuxue.identity.service.SessionPrincipal;
import java.time.ZoneOffset;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuditLogService {
    private final OperationLogMapper mapper;

    public AuditLogService(OperationLogMapper mapper) {
        this.mapper = mapper;
    }

    @Transactional(readOnly = true)
    public PageResponse<AuditLogResponse> search(SessionPrincipal actor, AuditQuery query) {
        actor.requireAdminPermission("audit.read");
        var from = query.fromUtc();
        var to = query.toUtc();
        if (from != null && to != null && !from.isBefore(to)) {
            throw ApiException.invalid("to", "结束时间须晚于开始时间");
        }
        Long operatorId = parseOperatorId(query.getOperatorId());
        var items = mapper.search(operatorId, query.getAction(), query.getTraceId(), from, to,
                query.getPageSize(), query.offset()).stream()
                .map(row -> new AuditLogResponse(
                        Long.toString(row.id()),
                        row.actorUserId() == null ? null : row.actorUserId().toString(),
                        row.actionCode(), row.targetTypeCode(),
                        row.targetId() == null ? null : row.targetId().toString(),
                        row.resultCode(), row.summary(),
                        row.createdAt().atOffset(ZoneOffset.UTC).withOffsetSameInstant(WebConfiguration.API_OFFSET),
                        row.traceId()))
                .toList();
        long total = mapper.count(operatorId, query.getAction(), query.getTraceId(), from, to);
        return new PageResponse<>(items, query.getPage(), query.getPageSize(), total);
    }

    private static Long parseOperatorId(String value) {
        try {
            return value == null ? null : Long.valueOf(value);
        } catch (NumberFormatException error) {
            throw ApiException.invalid("operatorId", "操作人 ID 无效");
        }
    }
}
