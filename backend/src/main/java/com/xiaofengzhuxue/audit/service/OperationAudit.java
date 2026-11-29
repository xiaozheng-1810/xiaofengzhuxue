package com.xiaofengzhuxue.audit.service;

import com.xiaofengzhuxue.audit.mapper.OperationLogMapper;
import com.xiaofengzhuxue.common.api.ApiException;
import com.xiaofengzhuxue.common.web.TraceFilter;
import com.xiaofengzhuxue.identity.service.SessionPrincipal;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Service
public class OperationAudit {
    private static final Logger log = LoggerFactory.getLogger(OperationAudit.class);

    private final OperationLogMapper mapper;
    private final ApplicationEventPublisher events;

    public OperationAudit(OperationLogMapper mapper, ApplicationEventPublisher events) {
        this.mapper = mapper;
        this.events = events;
    }

    public void success(SessionPrincipal actor, String action, String targetType, Long targetId) {
        write(new Entry(actor, action, targetType, targetId, TraceFilter.traceId(), "OK", null));
    }

    public void registration(long accountId, String role, Long unitId, long applicationId) {
        mapper.insert(accountId, role, unitId, "REGISTER_" + role, role + "_VERIFICATION",
                applicationId, TraceFilter.traceId(), "OK", null);
    }

    public void system(String action, String targetType, long targetId) {
        write(new Entry(null, action, targetType, targetId, java.util.UUID.randomUUID().toString(), "OK", null));
    }

    public void failure(SessionPrincipal actor, String action, String targetType, Long targetId, ApiException error) {
        write(new Entry(actor, action, targetType, targetId, TraceFilter.traceId(), error.code(), error.getMessage()));
    }

    public void failureOnRollback(SessionPrincipal actor, String action, String targetType,
                                  Long targetId, RuntimeException failure) {
        ApiException error = failure instanceof ApiException apiError ? apiError : ApiException.internalError();
        events.publishEvent(new Entry(actor, action, targetType, targetId,
                TraceFilter.traceId(), error.code(), error.getMessage()));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_ROLLBACK)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordRollback(Entry entry) {
        try {
            write(entry);
        } catch (RuntimeException failure) {
            log.error("写入失败审计时数据库异常，追踪编号 {}", entry.traceId());
        }
    }

    private void write(Entry entry) {
        SessionPrincipal actor = entry.actor();
        mapper.insert(actor == null ? null : actor.accountId(), actor == null ? null : actor.auditRoleCode(),
                actor == null ? null : actor.unitId(), entry.action(), entry.targetType(), entry.targetId(),
                entry.traceId(), entry.result(), entry.summary());
    }

    public record Entry(SessionPrincipal actor, String action, String targetType, Long targetId, String traceId,
                        String result, String summary) {}
}
