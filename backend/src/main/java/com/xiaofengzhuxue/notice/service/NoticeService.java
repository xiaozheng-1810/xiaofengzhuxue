package com.xiaofengzhuxue.notice.service;

import com.xiaofengzhuxue.audit.service.OperationAudit;
import com.xiaofengzhuxue.common.api.ApiException;
import com.xiaofengzhuxue.common.api.PageResponse;
import com.xiaofengzhuxue.common.api.WireValues;
import com.xiaofengzhuxue.identity.service.SessionPrincipal;
import com.xiaofengzhuxue.notice.dto.NoticeQuery;
import com.xiaofengzhuxue.notice.dto.NoticeResponse;
import com.xiaofengzhuxue.notice.entity.NoticeRow;
import com.xiaofengzhuxue.notice.mapper.NoticeMapper;
import com.xiaofengzhuxue.notice.mapper.NoticeTargetMapper;
import com.xiaofengzhuxue.qualification.mapper.QualificationMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class NoticeService {
    private final NoticeMapper notices;
    private final NoticeTargetMapper targets;
    private final QualificationMapper qualifications;
    private final OperationAudit audit;

    public NoticeService(NoticeMapper notices, NoticeTargetMapper targets, QualificationMapper qualifications, OperationAudit audit) {
        this.notices = notices;
        this.targets = targets;
        this.qualifications = qualifications;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public PageResponse<NoticeResponse> list(SessionPrincipal actor, NoticeQuery query) {
        var rows = notices.list(actor.accountId(), query.getUnread(), query.getType(), query.getPageSize(), query.offset());
        return new PageResponse<>(rows.stream().map(row -> view(actor, row)).toList(), query.getPage(), query.getPageSize(),
                notices.count(actor.accountId(), query.getUnread(), query.getType()));
    }

    @Transactional
    public NoticeResponse read(SessionPrincipal actor, String key) {
        long id = WireValues.id(key);
        if (notices.markRead(id, actor.accountId()) == 1) audit.success(actor, "MESSAGE_READ", "MESSAGE", id);
        var row = notices.find(id, actor.accountId());
        if (row == null) throw ApiException.notFound();
        return view(actor, row);
    }

    private NoticeResponse view(SessionPrincipal actor, NoticeRow row) {
        var target = resolve(actor, row);
        String title = target == null ? "业务通知" : row.title();
        String summary = target == null ? "当前账号无法查看该事项。" : row.body();
        return new NoticeResponse(Long.toString(row.id()), row.type(), title, summary, target,
                WireValues.responseTime(row.createdAt()), WireValues.responseTime(row.readAt()));
    }

    private NoticeResponse.Target resolve(SessionPrincipal actor, NoticeRow row) {
        var type = row.targetType();
        long key = row.targetId();
        NoticeTargetMapper.Link link;
        if ("STUDENT_VERIFICATION".equals(type)) {
            if (!can(actor, "student", "qualification", "SELF")) return null;
            return target("QUALIFICATION", targets.studentQualification(key, actor.accountId()));
        }
        if ("EMPLOYER_VERIFICATION".equals(type)) {
            if (actor.unitId() == null || !can(actor, "employer", "qualification", "OWN_UNIT")) return null;
            return target("QUALIFICATION", targets.employerQualification(key, actor.unitId(), actor.accountId()));
        }
        if (!"APPROVED".equals(actor.qualificationStatus())) return null;
        String permission = switch (type) {
            case "POST", "APPLICATION", "INVITATION", "LEAVE_REQUEST", "SHIFT_CHANGE" -> "recruitment";
            case "ATTENDANCE" -> "attendance";
            case "WORK_HOURS" -> "work-hours";
            case "SETTLEMENT", "APPEAL" -> "settlement";
            default -> null;
        };
        if (permission == null) return null;
        Long student = can(actor, "student", permission, "SELF") ? qualifications.studentId(actor.accountId()) : null;
        Long unit = can(actor, "employer", permission, "OWN_UNIT") ? actor.unitId() : null;
        if (student == null && unit == null) return null;
        link = switch (type) {
            case "POST" -> unit == null ? null : targets.post(key, unit);
            case "APPLICATION" -> targets.application(key, student, unit);
            case "INVITATION" -> targets.invitation(key, student, unit);
            case "LEAVE_REQUEST" -> targets.leave(key, student, unit);
            case "SHIFT_CHANGE" -> targets.change(key, student, unit);
            case "ATTENDANCE" -> targets.attendance(key, student, unit);
            case "WORK_HOURS" -> targets.work(key, student, unit);
            case "SETTLEMENT" -> student == null ? null : targets.settlement(key, student);
            case "APPEAL" -> targets.appeal(key, student, unit);
            default -> null;
        };
        return target(type, link);
    }

    private static boolean can(SessionPrincipal actor, String role, String feature, String scope) {
        return actor.hasPermission(role.toUpperCase(java.util.Locale.ROOT), role + "." + feature, scope);
    }

    private static NoticeResponse.Target target(String type, NoticeTargetMapper.Link link) {
        return link == null ? null : new NoticeResponse.Target(type, link.id(), link.shiftId(), link.applicationId());
    }
}
