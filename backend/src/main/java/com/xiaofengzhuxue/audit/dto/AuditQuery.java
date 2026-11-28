package com.xiaofengzhuxue.audit.dto;

import com.xiaofengzhuxue.common.api.PageQuery;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import org.springframework.format.annotation.DateTimeFormat;

public class AuditQuery extends PageQuery {
    @Pattern(regexp = "[1-9][0-9]{0,18}", message = "操作人 ID 无效")
    private String operatorId;

    @Size(max = 64, message = "操作编码最多 64 个字符")
    private String action;

    @Size(max = 64, message = "请求追踪编号最多 64 个字符")
    private String traceId;

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
    private OffsetDateTime from;

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
    private OffsetDateTime to;

    public String getOperatorId() { return operatorId; }
    public void setOperatorId(String operatorId) { this.operatorId = operatorId; }
    public String getAction() { return action; }
    public void setAction(String action) { this.action = action; }
    public String getTraceId() { return traceId; }
    public void setTraceId(String traceId) { this.traceId = traceId; }
    public OffsetDateTime getFrom() { return from; }
    public void setFrom(OffsetDateTime from) { this.from = from; }
    public OffsetDateTime getTo() { return to; }
    public void setTo(OffsetDateTime to) { this.to = to; }

    public LocalDateTime fromUtc() {
        return from == null ? null : from.withOffsetSameInstant(ZoneOffset.UTC).toLocalDateTime();
    }

    public LocalDateTime toUtc() {
        return to == null ? null : to.withOffsetSameInstant(ZoneOffset.UTC).toLocalDateTime();
    }
}
