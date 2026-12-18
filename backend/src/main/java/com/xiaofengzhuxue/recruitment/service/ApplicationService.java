package com.xiaofengzhuxue.recruitment.service;

import com.xiaofengzhuxue.audit.service.OperationAudit;
import com.xiaofengzhuxue.common.api.ApiException;
import com.xiaofengzhuxue.common.api.BatchItem;
import com.xiaofengzhuxue.common.api.PageResponse;
import com.xiaofengzhuxue.common.api.WireValues;
import com.xiaofengzhuxue.common.web.BusinessTime;
import com.xiaofengzhuxue.identity.service.SessionPrincipal;
import com.xiaofengzhuxue.notice.mapper.NoticeMapper;
import com.xiaofengzhuxue.recruitment.dto.ApplicationDto;
import com.xiaofengzhuxue.recruitment.dto.ApplicationQuery;
import com.xiaofengzhuxue.recruitment.dto.LocationDto;
import com.xiaofengzhuxue.recruitment.dto.RecruitmentDto;
import com.xiaofengzhuxue.recruitment.entity.ApplicationRows.*;
import com.xiaofengzhuxue.recruitment.entity.RecruitmentRows.Post;
import com.xiaofengzhuxue.recruitment.entity.RecruitmentRows.Shift;
import com.xiaofengzhuxue.recruitment.mapper.ApplicationMapper;
import com.xiaofengzhuxue.recruitment.mapper.LocationMapper;
import com.xiaofengzhuxue.recruitment.mapper.PlacementMapper;
import com.xiaofengzhuxue.recruitment.mapper.RecruitmentMapper;
import com.xiaofengzhuxue.rules.mapper.BusinessRulesMapper;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import static com.xiaofengzhuxue.recruitment.service.JobPostService.*;

@Service
public class ApplicationService {
    private static final String STUDENT_PERMISSION = "student.recruitment";
    private static final String EMPLOYER_PERMISSION = "employer.recruitment";

    private final ApplicationMapper mapper;
    private final RecruitmentMapper recruitment;
    private final LocationMapper locations;
    private final PlacementMapper placement;
    private final BusinessRulesMapper rules;
    private final JobPostService posts;
    private final RecruitmentAccess access;
    private final OperationAudit audit;
    private final NoticeMapper notices;
    private final TransactionTemplate write;

    public ApplicationService(ApplicationMapper mapper, RecruitmentMapper recruitment, LocationMapper locations, PlacementMapper placement,
                              BusinessRulesMapper rules, JobPostService posts, RecruitmentAccess access,
                              OperationAudit audit, NoticeMapper notices, PlatformTransactionManager transactions) {
        this.mapper = mapper;
        this.recruitment = recruitment;
        this.locations = locations;
        this.placement = placement;
        this.rules = rules;
        this.posts = posts;
        this.access = access;
        this.audit = audit;
        this.notices = notices;
        this.write = new TransactionTemplate(transactions);
        write.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        write.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public List<BatchItem<ApplicationDto.Application>> apply(SessionPrincipal actor, ApplicationDto.Apply input) {
        long student = access.student(actor, STUDENT_PERMISSION);
        long postId = WireValues.id(input.postId());
        distinct(input.shiftIds(), "shiftIds");
        return batch(actor, "APPLICATION_CREATE", input.shiftIds(),
                key -> applyOne(actor, student, postId, WireValues.id(key), input.note(), false));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ApplicationDto.Application waitlist(SessionPrincipal actor, String shiftId, ApplicationDto.Note input) {
        long student = access.student(actor, STUDENT_PERMISSION);
        long id = WireValues.id(shiftId);
        var shift = required(recruitment.shiftById(id));
        return applyOne(actor, student, shift.postId(), id, input == null ? null : input.note(), true);
    }

    private ApplicationDto.Application applyOne(SessionPrincipal actor, long studentId, long postId, long shiftId,
                                                String note, boolean waitlist) {
        lockStudent(studentId);
        long unitId = required(recruitment.unitForPost(postId));
        required(mapper.lockRegistrationScope(unitId, postId, shiftId));
        var check = required(mapper.checkApplication(studentId, unitId, postId, shiftId));
        var now = posts.now();
        checkRecruiting(check.postStatus(), check.activeTermsId(), check.shiftStatus(), check.startAt(), now);
        if (!now.isBefore(check.applyDeadlineAt())) throw deadline("班次报名已截止");
        if (check.alreadyApplied()) throw ApiException.duplicate("已有进行中的本班申请");
        if (waitlist && !check.isFull()) throw ApiException.conflict("班次有空位，请直接报名");
        if (!waitlist && check.isFull()) throw full();
        if (check.timeConflict()) throw timeConflict();
        mapper.createApplication(shiftId, studentId, waitlist ? "WAITLIST" : "REGULAR",
                waitlist ? "WAITLISTED" : "PENDING", optionalText(note));
        // Read the generated ID on this connection before the audit insert changes LAST_INSERT_ID().
        var created = required(mapper.insertedApplication(studentId, shiftId));
        audit.success(actor, waitlist ? "WAITLIST_APPLY" : "APPLICATION_CREATE", "APPLICATION", created.id());
        return application(created, false, false);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ApplicationDto.Application withdraw(SessionPrincipal actor, String key) {
        long studentId = access.student(actor, STUDENT_PERMISSION);
        lockStudent(studentId);
        var candidate = required(mapper.studentApplication(WireValues.id(key), studentId));
        posts.lockPost(candidate.postId(), candidate.unitId());
        lockShift(candidate.postId(), candidate.shiftId());
        var row = required(mapper.studentApplication(candidate.id(), studentId));
        if ("WITHDRAWN".equals(row.status())) return application(row, false, false);
        if (!List.of("PENDING", "WAITLISTED").contains(row.status())) throw ApiException.conflict("该申请不能撤回");
        change(row, "WITHDRAWN", actor.accountId(), posts.now(), null);
        mapper.closeInvitations(row.id(), "报名已撤回");
        audit.success(actor, "APPLICATION_WITHDRAW", "APPLICATION", row.id());
        return application(required(mapper.studentApplication(row.id(), studentId)), false, false);
    }

    @Transactional(readOnly = true)
    public PageResponse<ApplicationDto.Application> candidates(SessionPrincipal actor, String shiftId, ApplicationQuery query) {
        long unit = RecruitmentAccess.employer(actor, EMPLOYER_PERMISSION);
        var shift = required(recruitment.employerShift(WireValues.id(shiftId), unit));
        var post = required(recruitment.employerPost(shift.postId(), unit));
        boolean priority = post.activeTermsId() != null && required(recruitment.terms(post.activeTermsId())).hardshipPriority();
        String status = optionalText(query.getStatus());
        String keyword = LocationService.keyword(query.getKeyword());
        var items = mapper.candidates(unit, shift.id(), status, keyword, query.getPageSize(), query.offset()).stream()
                .map(row -> application(row, true, priority)).toList();
        return new PageResponse<>(items, query.getPage(), query.getPageSize(), mapper.countCandidates(unit, shift.id(), status, keyword));
    }

    public ApplicationDto.HireResult decide(SessionPrincipal actor, String key, ApplicationDto.Hire decision) {
        long unitId = RecruitmentAccess.employer(actor, EMPLOYER_PERMISSION);
        int attempts = 0;
        while (true) {
            try {
                return write.execute(status -> {
                    try {
                        return decideLocked(actor, unitId, WireValues.id(key), decision);
                    } catch (ApiException error) {
                        audit.failureOnRollback(actor, "APPLICATION_REVIEW", "APPLICATION", null, error);
                        throw error;
                    }
                });
            } catch (PriorityCandidatesChanged | ConcurrencyFailureException retry) {
                if (++attempts >= 3) throw ApiException.conflict("候选名单已变化，请重新核对");
            }
        }
    }

    private ApplicationDto.HireResult decideLocked(SessionPrincipal actor, long unitId, long id, ApplicationDto.Hire decision) {
        var candidate = required(mapper.employerApplication(id, unitId));
        var lockedStudents = new TreeSet<Long>();
        lockedStudents.add(candidate.studentId());
        boolean hire = "HIRE".equals(decision.decision());
        if (hire) mapper.hardshipCandidates(candidate.shiftId()).forEach(row -> lockedStudents.add(row.studentId()));
        for (long student : lockedStudents) {
            if (mapper.lockApprovedStudent(student) == null && student == candidate.studentId()) {
                throw ApiException.conflict("申请人资格已变更");
            }
        }
        var post = posts.lockPost(candidate.postId(), unitId);
        var shift = lockShift(post.id(), candidate.shiftId());
        var row = required(mapper.employerApplication(id, unitId));
        if (hire && "HIRED".equals(row.status())) {
            return new ApplicationDto.HireResult(application(row, true, false),
                    assignment(required(mapper.assignmentForApplication(id)), true), List.of());
        }
        if (!"PENDING".equals(row.status()) || !"REGULAR".equals(row.kind())) throw ApiException.conflict("该报名当前不能审核");
        var now = posts.now();
        checkRecruiting(post, shift, now);
        if (!hire) {
            change(row, "REJECTED", actor.accountId(), now, optionalText(decision.reason()));
            notifyStudent(row, "APPLICATION_REJECTED", "报名审核结果", "用工方已拒绝本班报名");
            audit.success(actor, "APPLICATION_REJECT", "APPLICATION", id);
            return new ApplicationDto.HireResult(application(required(mapper.employerApplication(id, unitId)), true, false), null, List.of());
        }
        var terms = required(recruitment.terms(post.activeTermsId()));
        if (terms.hardshipPriority() && !row.hardship()) {
            var priority = mapper.hardshipCandidates(shift.id()).stream().filter(item -> !item.timeConflict()).toList();
            if (priority.stream().anyMatch(item -> !lockedStudents.contains(item.studentId()))) throw new PriorityCandidatesChanged();
            if (!priority.isEmpty()) throw ApiException.conflict("该班次须先处理符合条件的困难学生申请");
        }
        var result = hire(row, shift, terms.id(), actor.accountId(), now);
        notifyStudent(row, "APPLICATION_HIRED", "已录用", "你已获录用，可在我的班次查看排班");
        audit.success(actor, "APPLICATION_HIRE", "APPLICATION", id);
        return new ApplicationDto.HireResult(application(required(mapper.employerApplication(id, unitId)), true, terms.hardshipPriority()),
                assignment(result, true), warnings(result.studentId(), result.startAt(), result.endAt()));
    }

    public List<BatchItem<ApplicationDto.Invitation>> invite(SessionPrincipal actor, String shiftId, ApplicationDto.Invite input) {
        long unitId = RecruitmentAccess.employer(actor, EMPLOYER_PERMISSION);
        long requestedShift = WireValues.id(shiftId);
        distinct(input.applicationIds(), "applicationIds");
        required(recruitment.employerShift(requestedShift, unitId));
        return batch(actor, "WAITLIST_INVITE", input.applicationIds(),
                key -> inviteOne(actor, unitId, requestedShift, WireValues.id(key)));
    }

    private ApplicationDto.Invitation inviteOne(SessionPrincipal actor, long unitId, long requestedShift, long id) {
        var candidate = required(mapper.employerApplication(id, unitId));
        if (candidate.shiftId() != requestedShift) throw ApiException.notFound();
        lockStudent(candidate.studentId());
        var post = posts.lockPost(candidate.postId(), unitId);
        var shift = lockShift(post.id(), candidate.shiftId());
        var row = required(mapper.employerApplication(id, unitId));
        var now = posts.now();
        checkRecruiting(post, shift, now);
        if (!"WAITLISTED".equals(row.status())) throw ApiException.conflict("只有候补申请可以发补位邀请");
        if (shift.occupied() >= shift.capacity()) throw full();
        for (var previous : mapper.invitationsForApplication(id)) {
            if ("PENDING".equals(previous.status())) {
                if (now.isBefore(previous.expiresAt())) return invitation(previous, now);
                mapper.respond(previous.id(), "EXPIRED", now);
            }
        }
        mapper.invite(id, actor.accountId(), now, shift.startAt());
        long invitationId = mapper.lastInsertId();
        notices.send(row.userId(), "invite:" + invitationId, "WAITLIST_INVITATION", "补位邀请",
                "你有一条候补补位邀请", "INVITATION", invitationId);
        audit.success(actor, "WAITLIST_INVITE", "INVITATION", invitationId);
        return invitation(required(mapper.employerInvitation(invitationId, unitId)), now);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ApplicationDto.InvitationResult respond(SessionPrincipal actor, String key, ApplicationDto.Respond decision) {
        long studentId = access.student(actor, STUDENT_PERMISSION);
        lockStudent(studentId);
        var candidate = required(mapper.studentInvitation(WireValues.id(key), studentId));
        var initial = required(mapper.studentApplication(candidate.applicationId(), studentId));
        var post = posts.lockPost(initial.postId(), initial.unitId());
        var shift = lockShift(post.id(), initial.shiftId());
        var row = required(mapper.studentApplication(initial.id(), studentId));
        var invite = required(mapper.studentInvitation(candidate.id(), studentId));
        var now = posts.now();
        boolean accept = "ACCEPT".equals(decision.decision());
        if (accept && "ACCEPTED".equals(invite.status())) {
            return new ApplicationDto.InvitationResult(invitation(invite, now),
                    assignment(required(mapper.assignmentForApplication(row.id())), false), List.of());
        }
        if (!accept && "DECLINED".equals(invite.status())) {
            return new ApplicationDto.InvitationResult(invitation(invite, now), null, List.of());
        }
        if (!now.isBefore(invite.expiresAt())) throw deadline("补位邀请已过期");
        if (!"PENDING".equals(invite.status()) || !"WAITLISTED".equals(row.status())) throw ApiException.conflict("该邀请已失效");
        checkRecruiting(post, shift, now);
        Assignment assignment = accept ? hire(row, shift, post.activeTermsId(), invite.invitedById(), now) : null;
        mapper.respond(invite.id(), accept ? "ACCEPTED" : "DECLINED", now);
        notices.send(invite.invitedById(), "invite-response:" + invite.id(), "INVITATION_RESPONSE", "补位邀请处理结果",
                accept ? "学生已接受补位邀请" : "学生已拒绝补位邀请", "INVITATION", invite.id());
        audit.success(actor, "WAITLIST_RESPOND", "INVITATION", invite.id());
        return new ApplicationDto.InvitationResult(invitation(required(mapper.studentInvitation(invite.id(), studentId)), now),
                assignment == null ? null : assignment(assignment, false),
                assignment == null ? List.of() : warnings(studentId, shift.startAt(), shift.endAt()));
    }

    @Transactional(readOnly = true)
    public PageResponse<ApplicationDto.Invitation> invitations(SessionPrincipal actor, ApplicationQuery query, boolean studentView) {
        Long studentId = studentView ? access.student(actor, STUDENT_PERMISSION) : null;
        Long unitId = studentView ? null : RecruitmentAccess.employer(actor, EMPLOYER_PERMISSION);
        Long shiftId = optionalId(query.getShiftId());
        String status = optionalText(query.getStatus());
        var now = posts.now();
        var rows = mapper.invitations(studentId, unitId, shiftId, status, now, query.getPageSize(), query.offset())
                .stream().map(row -> invitation(row, now)).toList();
        return new PageResponse<>(rows, query.getPage(), query.getPageSize(),
                mapper.countInvitations(studentId, unitId, shiftId, status, now));
    }

    @Transactional(readOnly = true)
    public PageResponse<ApplicationDto.MyShift> myShifts(SessionPrincipal actor, ApplicationQuery query) {
        long studentId = access.student(actor, STUDENT_PERMISSION);
        var from = WireValues.utc(query.getFrom());
        var to = WireValues.utc(query.getTo());
        validateRange(from, to);
        var now = posts.now();
        String view = query.getView();
        var rows = mapper.myApplications(studentId, view, from, to, now, query.getPageSize(), query.offset());
        var items = "APPLYING".equals(view) && !rows.isEmpty() ? pendingViews(studentId, rows, now)
                : rows.stream().map(row -> myShift(row, now)).toList();
        return new PageResponse<>(items, query.getPage(), query.getPageSize(), mapper.countMyApplications(studentId, view, from, to, now));
    }

    @Transactional(readOnly = true)
    public ApplicationDto.MyShift myShift(SessionPrincipal actor, String shiftId, String applicationId, String assignmentId) {
        long studentId = access.student(actor, STUDENT_PERMISSION);
        long shift = WireValues.id(shiftId);
        Application row;
        if (assignmentId != null) {
            var assigned = required(mapper.studentAssignment(WireValues.id(assignmentId), studentId));
            row = required(mapper.studentApplication(assigned.applicationId(), studentId));
            if (applicationId != null && row.id() != WireValues.id(applicationId)) throw ApiException.notFound();
        } else {
            row = applicationId == null ? required(mapper.latestStudentApplication(shift, studentId))
                    : required(mapper.studentApplication(WireValues.id(applicationId), studentId));
        }
        if (row.shiftId() != shift) throw ApiException.notFound();
        return myShift(row, posts.now());
    }

    @Transactional(readOnly = true)
    public Roster roster(SessionPrincipal actor, String key, ApplicationQuery query) {
        long unit = RecruitmentAccess.employer(actor, EMPLOYER_PERMISSION);
        var shift = required(recruitment.employerShift(WireValues.id(key), unit));
        var post = required(recruitment.employerPost(shift.postId(), unit));
        var now = posts.now();
        String status = optionalText(query.getStatus());
        if ("COMPLETED".equals(status)) {
            if (now.isBefore(shift.endAt())) return new Roster(shiftView(shift, post.status(), now),
                    new PageResponse<>(List.of(), query.getPage(), query.getPageSize(), 0));
            status = "ACTIVE";
        }
        var rows = mapper.roster(unit, shift.id(), status, query.getPageSize(), query.offset()).stream()
                .map(row -> assignment(row, true)).toList();
        return new Roster(shiftView(shift, post.status(), now),
                new PageResponse<>(rows, query.getPage(), query.getPageSize(), mapper.countRoster(unit, shift.id(), status)));
    }

    private List<ApplicationDto.MyShift> pendingViews(long studentId, List<Application> rows, LocalDateTime now) {
        var ids = rows.stream().map(Application::id).toList();
        var shifts = mapper.pendingShifts(studentId, ids).stream()
                .collect(Collectors.toMap(ApplicationMapper.PendingShift::applicationId, Function.identity()));
        var invites = mapper.pendingInvitations(studentId, ids).stream()
                .collect(Collectors.groupingBy(Invitation::applicationId));
        return rows.stream().map(row -> {
            var item = required(shifts.get(row.id()));
            var shift = new Shift(item.shiftId(), item.postId(), item.unitId(), item.startAt(), item.endAt(),
                    item.deadline(), item.capacity(), item.occupied(), item.status(), null);
            var location = new LocationDto.Location(Long.toString(item.locationId()), item.name(), item.address());
            var invitations = invites.getOrDefault(row.id(), List.of()).stream().map(i -> invitation(i, now)).toList();
            return new ApplicationDto.MyShift(item.title(), location, application(row, false, false),
                    shiftView(shift, item.postStatus(), now), null, invitations, List.of(), List.of());
        }).toList();
    }

    private ApplicationDto.MyShift myShift(Application row, LocalDateTime now) {
        var post = required(recruitment.employerPost(row.postId(), row.unitId()));
        var shift = required(recruitment.shift(row.shiftId(), post.id()));
        var assigned = mapper.assignmentForApplication(row.id());
        Long termsId = assigned == null ? post.activeTermsId() : assigned.termsId();
        var terms = required(recruitment.terms(termsId));
        var location = LocationService.view(required(locations.version(terms.locationVersionId())));
        var invitations = mapper.invitationsForApplication(row.id()).stream().map(item -> invitation(item, now)).toList();
        var leaves = assigned == null ? List.<ApplicationDto.LeaveRequest>of()
                : placement.assignmentLeaves(assigned.id()).stream().map(ApplicationService::leaveView).toList();
        var changes = assigned == null ? List.<ApplicationDto.ShiftChange>of()
                : placement.assignmentChanges(assigned.id()).stream().map(item -> changeView(item, now)).toList();
        return new ApplicationDto.MyShift(post.title(), location, application(row, false, false),
                shiftView(shift, post.status(), now), assigned == null ? null : assignment(assigned, false),
                invitations, leaves, changes);
    }

    public Assignment hire(Application row, Shift shift, long termsId, long actor, LocalDateTime now) {
        return hire(row, shift, termsId, actor, now, row.kind());
    }

    public Assignment hire(Application row, Shift shift, long termsId, long actor, LocalDateTime now, String source) {
        assertCapacityAndConflict(row.studentId(), shift, null);
        try {
            mapper.assign(shift.id(), row.studentId(), row.id(), termsId, source, actor, now);
        } catch (DuplicateKeyException duplicate) {
            throw ApiException.conflict("该班次已存在录用结果");
        }
        long id = mapper.lastInsertId();
        mapper.attendance(id);
        change(row, "HIRED", actor, now, null);
        return required(mapper.assignmentForApplication(row.id()));
    }

    public void assertCapacityAndConflict(long student, Shift shift, Long excluded) {
        if (shift.occupied() >= shift.capacity()) throw full();
        if (mapper.conflicts(student, shift.startAt(), shift.endAt(), excluded) > 0) throw timeConflict();
    }

    public void lockStudent(long id) {
        if (mapper.lockApprovedStudent(id) == null) throw ApiException.conflict("学生资格已变更");
    }

    public Shift lockShift(long postId, long shiftId) {
        if (recruitment.lockShift(postId, shiftId) == null) throw ApiException.notFound();
        return required(recruitment.shift(shiftId, postId));
    }

    public static void checkRecruiting(Post post, Shift shift, LocalDateTime now) {
        checkRecruiting(post.status(), post.activeTermsId(), shift.status(), shift.startAt(), now);
    }

    private static void checkRecruiting(String postStatus, Long activeTermsId, String shiftStatus,
                                        LocalDateTime startAt, LocalDateTime now) {
        if (!"PUBLISHED".equals(postStatus) || activeTermsId == null || !"SCHEDULED".equals(shiftStatus))
            throw ApiException.conflict("岗位或班次当前不可招聘");
        if (!now.isBefore(startAt)) throw deadline("班次已开班");
    }

    private void change(Application row, String status, long actor, LocalDateTime now, String reason) {
        if (mapper.changeApplication(row.id(), row.status(), status, actor, now, reason) != 1)
            throw ApiException.conflict("报名状态已变更");
    }

    public ApplicationDto.Assignment assignment(Assignment row, boolean employer) {
        var terms = required(recruitment.terms(row.termsId()));
        String status = "ACTIVE".equals(row.status()) && !posts.now().isBefore(row.endAt()) ? "COMPLETED" : row.status();
        return new ApplicationDto.Assignment(Long.toString(row.id()), Long.toString(row.applicationId()), Long.toString(row.shiftId()),
                Long.toString(row.studentId()), status, terms.revisionNo(), Long.toString(terms.locationId()),
                terms.hourlyRate().toPlainString(), subsidy(terms), employer ? row.realName() : null);
    }

    public List<ApplicationDto.Warning> warnings(long studentId, LocalDateTime start, LocalDateTime end) {
        var result = new ArrayList<ApplicationDto.Warning>();
        for (var month : BusinessTime.months(start, end)) {
            var limit = rules.effectiveLimit(month.atDay(1));
            if (limit == null) continue;
            var from = BusinessTime.beginning(month);
            var to = BusinessTime.beginning(month.plusMonths(1));
            long minutes = mapper.activeIntervals(studentId, from, to).stream()
                    .mapToLong(interval -> BusinessTime.overlapMillis(interval.startAt(), interval.endAt(), from, to))
                    .sum() / 60000;
            if (minutes > limit.limitMinutes()) result.add(new ApplicationDto.Warning(
                    "PROJECTED_MONTH_LIMIT_EXCEEDED", month.toString(), limit.limitMinutes(), minutes));
        }
        return result;
    }

    private static ApplicationDto.Application application(Application row, boolean employer, boolean priority) {
        String no = row.studentNo();
        String masked = no == null || no.length() <= 4 ? null : "****" + no.substring(no.length() - 4);
        var student = employer ? new ApplicationDto.Student(Long.toString(row.studentId()), row.realName(), masked,
                priority ? row.hardship() : null) : null;
        return new ApplicationDto.Application(Long.toString(row.id()), Long.toString(row.shiftId()), Long.toString(row.postId()),
                row.kind(), row.status(), row.applyNote(), row.closeReason(), row.timeConflict(), WireValues.responseTime(row.createdAt()), student);
    }

    private static ApplicationDto.Invitation invitation(Invitation row, LocalDateTime now) {
        String status = "PENDING".equals(row.status()) && !now.isBefore(row.expiresAt()) ? "EXPIRED" : row.status();
        return new ApplicationDto.Invitation(Long.toString(row.id()), Long.toString(row.applicationId()), Long.toString(row.shiftId()),
                status, WireValues.responseTime(row.expiresAt()), WireValues.responseTime(row.respondedAt()));
    }

    public static ApplicationDto.LeaveRequest leaveView(Leave row) {
        return new ApplicationDto.LeaveRequest(Long.toString(row.id()), Long.toString(row.assignmentId()),
                Long.toString(row.shiftId()), row.reason(), row.status(), row.reviewNote(),
                WireValues.responseTime(row.submittedAt()), WireValues.responseTime(row.reviewedAt()));
    }

    public ApplicationDto.ShiftChange changeView(Change row, LocalDateTime now) {
        var source = required(mapper.employerAssignment(row.sourceAssignmentId(), row.unitId()));
        var from = required(recruitment.employerShift(source.shiftId(), row.unitId()));
        var to = required(recruitment.employerShift(row.targetShiftId(), row.unitId()));
        var fromPost = required(recruitment.employerPost(from.postId(), row.unitId()));
        var toPost = required(recruitment.employerPost(to.postId(), row.unitId()));
        String status = "PENDING".equals(row.status()) && !now.isBefore(row.expiresAt()) ? "EXPIRED" : row.status();
        return new ApplicationDto.ShiftChange(Long.toString(row.id()), Long.toString(source.id()),
                shiftView(from, fromPost.status(), now), shiftView(to, toPost.status(), now), row.reason(), status,
                WireValues.responseTime(row.createdAt()), WireValues.responseTime(row.expiresAt()),
                WireValues.responseTime(row.respondedAt()));
    }

    private void notifyStudent(Application row, String event, String title, String body) {
        notices.send(row.userId(), event + ":" + row.id(), event, title, body, "APPLICATION", row.id());
    }

    private <T> List<BatchItem<T>> batch(SessionPrincipal actor, String action, List<String> keys,
                                         Function<String, T> operation) {
        var result = new ArrayList<BatchItem<T>>();
        for (String key : keys) {
            try {
                var data = write.execute(status -> {
                    try {
                        return operation.apply(key);
                    } catch (ApiException error) {
                        audit.failureOnRollback(actor, action, "APPLICATION", null, error);
                        throw error;
                    }
                });
                result.add(BatchItem.success(key, data));
            } catch (ApiException error) {
                result.add(BatchItem.failure(key, error));
            }
        }
        return result;
    }

    private static void distinct(List<String> keys, String field) {
        if (Set.copyOf(keys).size() != keys.size()) throw ApiException.invalid(field, "批量编号不能重复");
    }

    public static ApiException deadline(String message) {
        return new ApiException(HttpStatus.CONFLICT, "DEADLINE_PASSED", message);
    }

    private static ApiException full() {
        return new ApiException(HttpStatus.CONFLICT, "SHIFT_FULL", "班次已满员");
    }

    private static ApiException timeConflict() {
        return new ApiException(HttpStatus.CONFLICT, "SHIFT_TIME_CONFLICT", "与已有排班时间冲突");
    }

    public record Roster(RecruitmentDto.Shift shift, PageResponse<ApplicationDto.Assignment> roster) {}
    private static final class PriorityCandidatesChanged extends RuntimeException {}
}
