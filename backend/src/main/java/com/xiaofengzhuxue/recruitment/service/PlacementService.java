package com.xiaofengzhuxue.recruitment.service;

import com.xiaofengzhuxue.audit.service.OperationAudit;
import com.xiaofengzhuxue.common.api.ApiException;
import com.xiaofengzhuxue.common.api.PageResponse;
import com.xiaofengzhuxue.common.api.WireValues;
import com.xiaofengzhuxue.identity.service.SessionPrincipal;
import com.xiaofengzhuxue.notice.mapper.NoticeMapper;
import com.xiaofengzhuxue.recruitment.dto.ApplicationDto;
import com.xiaofengzhuxue.recruitment.dto.ApplicationQuery;
import com.xiaofengzhuxue.recruitment.dto.RecruitmentDto;
import com.xiaofengzhuxue.recruitment.entity.ApplicationRows.*;
import com.xiaofengzhuxue.recruitment.entity.RecruitmentRows.Post;
import com.xiaofengzhuxue.recruitment.entity.RecruitmentRows.Shift;
import com.xiaofengzhuxue.recruitment.mapper.ApplicationMapper;
import com.xiaofengzhuxue.recruitment.mapper.PlacementMapper;
import com.xiaofengzhuxue.recruitment.mapper.RecruitmentMapper;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import static com.xiaofengzhuxue.recruitment.service.JobPostService.*;

@Service
public class PlacementService {
    private final PlacementMapper placement;
    private final ApplicationMapper mapper;
    private final RecruitmentMapper recruitment;
    private final JobPostService posts;
    private final ApplicationService applications;
    private final RecruitmentAccess access;
    private final OperationAudit audit;
    private final NoticeMapper notices;
    private final TransactionTemplate write;

    public PlacementService(PlacementMapper placement, ApplicationMapper mapper, RecruitmentMapper recruitment,
                            JobPostService posts, ApplicationService applications, RecruitmentAccess access,
                            OperationAudit audit, NoticeMapper notices, PlatformTransactionManager transactions) {
        this.placement = placement;
        this.mapper = mapper;
        this.recruitment = recruitment;
        this.posts = posts;
        this.applications = applications;
        this.access = access;
        this.audit = audit;
        this.notices = notices;
        this.write = new TransactionTemplate(transactions);
        write.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ApplicationDto.LeaveRequest leave(SessionPrincipal actor, String assignmentId, ApplicationDto.Leave input) {
        long studentId = access.student(actor, "student.recruitment");
        applications.lockStudent(studentId);
        var initial = required(mapper.studentAssignment(WireValues.id(assignmentId), studentId));
        posts.lockPost(initial.postId(), initial.unitId());
        applications.lockShift(initial.postId(), initial.shiftId());
        var assigned = required(mapper.studentAssignment(initial.id(), studentId));
        var now = posts.now();
        releasable(assigned, now);
        try {
            placement.createLeave(assigned.id(), input.reason().strip(), now);
        } catch (DuplicateKeyException conflict) {
            throw ApiException.duplicate("已有待审核的请假申请");
        }
        long id = mapper.lastInsertId();
        for (long member : recruitment.activeUnitMembers(assigned.unitId())) {
            notices.send(member, "leave:" + id, "LEAVE_REVIEW", "待审核请假", "本单位有新的请假申请", "LEAVE_REQUEST", id);
        }
        audit.success(actor, "LEAVE_SUBMIT", "LEAVE_REQUEST", id);
        return ApplicationService.leaveView(required(placement.studentLeave(id, studentId)));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ApplicationDto.LeaveRequest reviewLeave(SessionPrincipal actor, String requestId, ApplicationDto.ReviewLeave input) {
        long unit = RecruitmentAccess.employer(actor, "employer.recruitment");
        var request = required(placement.employerLeave(WireValues.id(requestId), unit));
        placement.lockStudent(request.studentId());
        var initial = required(mapper.employerAssignment(request.assignmentId(), unit));
        posts.lockPost(initial.postId(), unit);
        applications.lockShift(initial.postId(), initial.shiftId());
        var current = required(placement.employerLeave(request.id(), unit));
        boolean approve = "APPROVE".equals(input.decision());
        String next = approve ? "APPROVED" : "REJECTED";
        if (next.equals(current.status())) return ApplicationService.leaveView(current);
        if (!"PENDING".equals(current.status())) throw ApiException.conflict("该请假申请已处理");
        var assignment = required(mapper.employerAssignment(initial.id(), unit));
        var now = posts.now();
        releasable(assignment, now);
        String reason = optionalText(input.reason());
        if (placement.decideLeave(current.id(), next, actor.accountId(), now, reason) != 1)
            throw ApiException.conflict("请假申请状态已变更");
        if (approve) {
            release(assignment, "LEAVE_APPROVED", now, "请假已获批");
            placement.closeChanges(assignment.id(), "原班请假已获批");
        }
        notices.send(assignment.userId(), "leave-review:" + request.id(), "LEAVE_RESULT", "请假审核结果",
                approve ? "请假已获批" : "请假申请未通过，可查看审核结果", "LEAVE_REQUEST", current.id());
        audit.success(actor, "LEAVE_REVIEW", "LEAVE_REQUEST", current.id());
        return ApplicationService.leaveView(required(placement.employerLeave(current.id(), unit)));
    }

    @Transactional(readOnly = true)
    public PageResponse<ApplicationDto.LeaveRequest> leaves(SessionPrincipal actor, ApplicationQuery query) {
        long unit = RecruitmentAccess.employer(actor, "employer.recruitment");
        Long shift = optionalId(query.getShiftId());
        String status = optionalText(query.getStatus());
        var rows = placement.employerLeaves(unit, shift, status, query.getPageSize(), query.offset()).stream()
                .map(ApplicationService::leaveView).toList();
        return new PageResponse<>(rows, query.getPage(), query.getPageSize(), placement.countLeaves(unit, shift, status));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ApplicationDto.ShiftChange propose(SessionPrincipal actor, String assignmentId, ApplicationDto.Change input) {
        long unit = RecruitmentAccess.employer(actor, "employer.recruitment");
        var initial = required(mapper.employerAssignment(WireValues.id(assignmentId), unit));
        var target = required(recruitment.employerShift(WireValues.id(input.targetShiftId()), unit));
        if (initial.shiftId() == target.id()) throw ApiException.invalid("targetShiftId", "请选择其他班次");
        applications.lockStudent(initial.studentId());
        var locked = lockBoth(unit, initial, target);
        var original = required(mapper.employerAssignment(initial.id(), unit));
        var now = posts.now();
        releasable(original, now);
        ApplicationService.checkRecruiting(locked.targetPost(), locked.targetShift(), now);
        var expires = original.startAt().isBefore(locked.targetShift().startAt())
                ? original.startAt() : locked.targetShift().startAt();
        for (var previous : placement.assignmentChanges(original.id())) {
            if (previous.sourceAssignmentId() == original.id() && "PENDING".equals(previous.status())
                    && !now.isBefore(previous.expiresAt())) {
                placement.respond(previous.id(), "EXPIRED", now, null);
            }
        }
        try {
            placement.createChange(original.id(), target.id(), actor.accountId(), optionalText(input.reason()), expires);
        } catch (DuplicateKeyException conflict) {
            throw ApiException.duplicate("原班已有待答复的调班请求");
        }
        long id = mapper.lastInsertId();
        notices.send(original.userId(), "shift-change:" + id, "SHIFT_CHANGE", "待确认调班", "用工方提出调班，可查看目标班次",
                "SHIFT_CHANGE", id);
        audit.success(actor, "SHIFT_CHANGE_PROPOSE", "SHIFT_CHANGE", id);
        return applications.changeView(required(placement.employerChange(id, unit)), now);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ApplicationDto.ShiftChangeResult respond(SessionPrincipal actor, String requestId, ApplicationDto.Respond input) {
        long studentId = access.student(actor, "student.recruitment");
        applications.lockStudent(studentId);
        var initial = required(placement.studentChange(WireValues.id(requestId), studentId));
        var source = required(mapper.studentAssignment(initial.sourceAssignmentId(), studentId));
        var target = required(recruitment.employerShift(initial.targetShiftId(), source.unitId()));
        var locked = lockBoth(source.unitId(), source, target);
        var current = required(placement.studentChange(initial.id(), studentId));
        var now = posts.now();
        boolean accept = "ACCEPT".equals(input.decision());
        String next = accept ? "ACCEPTED" : "DECLINED";
        if (next.equals(current.status())) {
            var existing = current.targetAssignmentId() == null ? null
                    : applications.assignment(required(mapper.studentAssignment(current.targetAssignmentId(), studentId)), false);
            return new ApplicationDto.ShiftChangeResult(applications.changeView(current, now), existing, List.of());
        }
        if (!now.isBefore(current.expiresAt())) throw ApplicationService.deadline("调班请求已过期");
        if (!"PENDING".equals(current.status())) throw ApiException.conflict("调班请求已失效");
        Assignment assigned = null;
        if (accept) {
            source = required(mapper.studentAssignment(source.id(), studentId));
            releasable(source, now);
            ApplicationService.checkRecruiting(locked.targetPost(), locked.targetShift(), now);
            applications.assertCapacityAndConflict(studentId, locked.targetShift(), source.id());
            var application = mapper.openApplication(target.id(), studentId);
            if (application == null) {
                mapper.createApplication(target.id(), studentId, "TRANSFER", "PENDING", null);
                application = required(mapper.studentApplication(mapper.lastInsertId(), studentId));
            }
            long termsId = target.postId() == source.postId() ? source.termsId() : locked.targetPost().activeTermsId();
            release(source, "MOVED", now, "调班已生效");
            placement.closeLeaves(source.id(), "原排班已调出");
            mapper.closeInvitations(application.id(), "调班已录用");
            assigned = applications.hire(application, locked.targetShift(), termsId, current.requestedById(), now, "TRANSFER");
        }
        if (placement.respond(current.id(), next, now, assigned == null ? null : assigned.id()) != 1)
            throw ApiException.conflict("调班请求状态已变更");
        notices.send(current.requestedById(), "shift-change-response:" + current.id(), "SHIFT_CHANGE_RESULT", "调班结果",
                accept ? "学生已确认调班" : "学生未接受调班，保留原班", "SHIFT_CHANGE", current.id());
        audit.success(actor, "SHIFT_CHANGE_RESPOND", "SHIFT_CHANGE", current.id());
        return new ApplicationDto.ShiftChangeResult(
                applications.changeView(required(placement.studentChange(current.id(), studentId)), now),
                assigned == null ? null : applications.assignment(assigned, false),
                assigned == null ? List.of() : applications.warnings(studentId, assigned.startAt(), assigned.endAt()));
    }

    @Transactional(readOnly = true)
    public PageResponse<ApplicationDto.ShiftChange> changes(SessionPrincipal actor, ApplicationQuery query, boolean student) {
        Long studentId = student ? access.student(actor, "student.recruitment") : null;
        Long unitId = student ? null : RecruitmentAccess.employer(actor, "employer.recruitment");
        Long shiftId = optionalId(query.getShiftId());
        String status = optionalText(query.getStatus());
        var now = posts.now();
        var rows = placement.changes(studentId, unitId, shiftId, status, now, query.getPageSize(), query.offset())
                .stream().map(row -> applications.changeView(row, now)).toList();
        return new PageResponse<>(rows, query.getPage(), query.getPageSize(),
                placement.countChanges(studentId, unitId, shiftId, status, now));
    }

    public RecruitmentDto.Shift cancelShift(SessionPrincipal actor, String key, ApplicationDto.Leave input) {
        long unit = RecruitmentAccess.employer(actor, "employer.recruitment");
        long id = WireValues.id(key);
        for (int attempt = 0; attempt < 3; attempt++) {
            try {
                return write.execute(status -> cancelLocked(actor, unit, id, input.reason().strip()));
            } catch (AssignmentsChanged | ConcurrencyFailureException retry) {
                if (attempt == 2) throw ApiException.conflict("班次排班已变更，请重新操作");
            }
        }
        throw new IllegalStateException("班次取消重试未结束");
    }

    private RecruitmentDto.Shift cancelLocked(SessionPrincipal actor, long unit, long id, String reason) {
        var initial = required(recruitment.employerShift(id, unit));
        List<Long> lockedStudents = placement.assignedStudents(id, unit);
        lockedStudents.forEach(placement::lockStudent);
        var post = posts.lockPost(initial.postId(), unit);
        var shift = applications.lockShift(post.id(), id);
        var now = posts.now();
        if ("CANCELLED".equals(shift.status())) return shiftView(shift, post.status(), now);
        if (!now.isBefore(shift.startAt()) || placement.anyPunch(id) != null)
            throw ApiException.conflict("班次已开始或已有打卡，无法整班取消");
        if (!lockedStudents.containsAll(placement.assignedStudents(id, unit))) throw new AssignmentsChanged();
        if (placement.cancelShift(id, post.id(), actor.accountId(), now, reason) != 1)
            throw ApiException.conflict("班次状态已变更");
        for (var assignment : mapper.roster(unit, id, "ACTIVE", Integer.MAX_VALUE, 0)) {
            release(assignment, "CANCELLED", now, reason);
            placement.closeLeaves(assignment.id(), "班次已取消");
            notices.send(assignment.userId(), "shift-cancel:" + id, "SHIFT_CANCELLED", "班次已取消",
                    "已录用班次取消，可查看详情", "APPLICATION", assignment.applicationId());
        }
        placement.closeShiftInvitations(id, "班次已取消");
        placement.closeShiftApplications(id, "班次已取消");
        placement.closeShiftChanges(id, "班次已取消");
        audit.success(actor, "SHIFT_CANCEL", "SHIFT", id);
        return shiftView(required(recruitment.shift(id, post.id())), post.status(), now);
    }

    private Locked lockBoth(long unit, Assignment source, Shift target) {
        posts.lockUnit(unit);
        long lowPost = Math.min(source.postId(), target.postId());
        long highPost = Math.max(source.postId(), target.postId());
        if (recruitment.lockPost(lowPost, unit) == null
                || (lowPost != highPost && recruitment.lockPost(highPost, unit) == null)) throw ApiException.notFound();
        if (source.shiftId() < target.id()) {
            applications.lockShift(source.postId(), source.shiftId());
            target = applications.lockShift(target.postId(), target.id());
        } else {
            target = applications.lockShift(target.postId(), target.id());
            applications.lockShift(source.postId(), source.shiftId());
        }
        return new Locked(required(recruitment.employerPost(target.postId(), unit)), target);
    }

    private void releasable(Assignment item, LocalDateTime now) {
        if (!"ACTIVE".equals(item.status()) || !now.isBefore(item.startAt()) || placement.punches(item.id()) > 0)
            throw ApiException.conflict("该排班已失效、开班或有打卡记录");
    }

    private void release(Assignment item, String status, LocalDateTime now, String reason) {
        if (placement.release(item.id(), status, now, reason) != 1) throw ApiException.conflict("排班状态已变更");
        placement.voidAttendance(item.id());
    }

    private record Locked(Post targetPost, Shift targetShift) {}
    private static final class AssignmentsChanged extends RuntimeException {}
}
