package com.xiaofengzhuxue.attendance.service;

import com.xiaofengzhuxue.attendance.dto.AttendanceDto;
import com.xiaofengzhuxue.attendance.dto.AttendanceQuery;
import com.xiaofengzhuxue.attendance.entity.AttendanceRows.Case;
import com.xiaofengzhuxue.attendance.entity.AttendanceRows.Makeup;
import com.xiaofengzhuxue.attendance.mapper.AttendanceMapper;
import com.xiaofengzhuxue.audit.service.OperationAudit;
import com.xiaofengzhuxue.common.api.ApiException;
import com.xiaofengzhuxue.common.api.PageResponse;
import com.xiaofengzhuxue.common.api.WireValues;
import com.xiaofengzhuxue.common.web.BusinessTime;
import com.xiaofengzhuxue.identity.service.SessionPrincipal;
import com.xiaofengzhuxue.notice.mapper.NoticeMapper;
import com.xiaofengzhuxue.recruitment.entity.LocationRow;
import com.xiaofengzhuxue.recruitment.mapper.LocationMapper;
import com.xiaofengzhuxue.recruitment.mapper.PlacementMapper;
import com.xiaofengzhuxue.recruitment.mapper.RecruitmentMapper;
import com.xiaofengzhuxue.recruitment.service.ApplicationService;
import com.xiaofengzhuxue.recruitment.service.JobPostService;
import com.xiaofengzhuxue.recruitment.service.RecruitmentAccess;
import com.xiaofengzhuxue.workhour.service.InShiftWorkService;
import com.xiaofengzhuxue.workhour.service.StudentMonthLock;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AttendanceService {
    private static final String IN = "CHECK_IN";
    private static final String STUDENT = "student.attendance";
    private static final String EMPLOYER = "employer.attendance";

    private final AttendanceMapper mapper;
    private final PlacementMapper placement;
    private final RecruitmentMapper recruitment;
    private final LocationMapper locations;
    private final RecruitmentAccess access;
    private final JobPostService posts;
    private final ApplicationService applications;
    private final StudentMonthLock months;
    private final InShiftWorkService work;
    private final OperationAudit audit;
    private final NoticeMapper notices;

    public AttendanceService(AttendanceMapper mapper, PlacementMapper placement, RecruitmentMapper recruitment,
                             LocationMapper locations, RecruitmentAccess access, JobPostService posts,
                             ApplicationService applications, StudentMonthLock months, InShiftWorkService work,
                             OperationAudit audit, NoticeMapper notices) {
        this.mapper = mapper;
        this.placement = placement;
        this.recruitment = recruitment;
        this.locations = locations;
        this.access = access;
        this.posts = posts;
        this.applications = applications;
        this.months = months;
        this.work = work;
        this.audit = audit;
        this.notices = notices;
    }

    @Transactional(readOnly = true)
    public AttendanceDto.Matches matches(SessionPrincipal actor, AttendanceDto.Match input) {
        long student = access.student(actor, STUDENT);
        var location = location(input.qrToken().strip());
        var candidates = candidates(student, location.id(), input.action(), posts.now()).stream().map(AttendanceService::candidate).toList();
        return new AttendanceDto.Matches(candidates, candidates.size() > 1);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public AttendanceDto.Checked checkIn(SessionPrincipal actor, AttendanceDto.CheckIn input) {
        var received = posts.now();
        long student = access.student(actor, STUDENT);
        byte[] key = uuid(input.requestId());
        String token = input.qrToken().strip();
        Long assignment = input.assignmentId() == null ? null : WireValues.id(input.assignmentId());
        byte[] digest = digest(token, input.action(), assignment);
        applications.lockStudent(student);
        var replay = mapper.replay(student, key);
        if (replay != null) {
            if (!MessageDigest.isEqual(replay.requestSha256(), digest)) {
                throw ApiException.conflict("该请求编号已用于不同的打卡参数");
            }
            return checked(required(mapper.studentCase(replay.assignmentId(), student)), replay.action(), replay.punchedAt());
        }
        var location = location(token);
        Case candidate = choose(student, location.id(), input.action(), assignment, received);
        lockCase(candidate);
        Case row = required(mapper.studentCase(candidate.assignmentId(), student));
        if (row.locationId() != location(token).id() || !"ACTIVE".equals(row.assignmentStatus())) throw noMatch();
        var punch = mapper.punch(row.id(), input.action());
        if (punch != null) {
            mapper.addRequest(student, key, digest, punch.id());
            return checked(row, input.action(), punch.punchedAt());
        }
        if (!window(row, input.action(), received)) throw noMatch();
        mapper.addPunch(row.id(), row.locationId(), input.action(), received);
        long punchId = mapper.lastInsertId();
        mapper.addRequest(student, key, digest, punchId);
        var inAt = IN.equals(input.action()) ? received : row.verifiedInAt();
        var outAt = IN.equals(input.action()) ? row.verifiedOutAt() : received;
        changeTimes(row, inAt, outAt, received);
        var updated = required(mapper.studentCase(row.assignmentId(), student));
        work.generate(updated, received);
        audit.success(actor, "ATTENDANCE_" + input.action(), "ATTENDANCE", row.assignmentId());
        return checked(updated, input.action(), received);
    }

    private Case choose(long student, long location, String action, Long id, LocalDateTime now) {
        if (id != null) {
            var row = mapper.studentCase(id, student);
            if (row == null || row.locationId() != location || !"ACTIVE".equals(row.assignmentStatus())
                    || (!window(row, action, now) && mapper.punch(row.id(), action) == null)) throw noMatch();
            return row;
        }
        var candidates = candidates(student, location, action, now);
        if (candidates.isEmpty()) throw noMatch();
        if (candidates.size() != 1) throw ApiException.conflict("SHIFT_SELECTION_REQUIRED", "请选择需要打卡的班次",
                Map.of("candidates", candidates.stream().map(AttendanceService::candidate).toList()));
        return candidates.getFirst();
    }

    private List<Case> candidates(long student, long location, String action, LocalDateTime now) {
        return mapper.possible(student, location, now).stream().filter(row -> window(row, action, now)
                || mapper.punch(row.id(), action) != null).toList();
    }

    @Transactional(readOnly = true)
    public PageResponse<AttendanceDto.Attendance> list(SessionPrincipal actor, String shiftKey, AttendanceQuery query) {
        Long student = shiftKey == null ? access.student(actor, STUDENT) : null;
        Long unit = shiftKey == null ? null : RecruitmentAccess.employer(actor, EMPLOYER);
        Long shift = shiftKey == null ? null : WireValues.id(shiftKey);
        if (shift != null) required(recruitment.employerShift(shift, unit));
        var from = WireValues.utc(query.getFrom());
        var to = WireValues.utc(query.getTo());
        if (from != null && to != null && !from.isBefore(to)) throw ApiException.invalid("to", "结束时间须晚于开始");
        var items = mapper.list(student, unit, shift, from, to, query.getStatus(), query.getFlag(),
                        query.getPageSize(), query.offset()).stream().map(row -> view(row, unit != null)).toList();
        return new PageResponse<>(items, query.getPage(), query.getPageSize(),
                mapper.count(student, unit, shift, from, to, query.getStatus(), query.getFlag()));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public AttendanceDto.MakeupRequest submitMakeup(SessionPrincipal actor, String key, AttendanceDto.Makeup input) {
        var received = posts.now();
        long student = access.student(actor, STUDENT);
        applications.lockStudent(student);
        var initial = required(mapper.studentCase(WireValues.id(key), student));
        lockCase(initial);
        var row = required(mapper.studentCase(initial.assignmentId(), student));
        checkActive(row);
        if (!received.isBefore(row.endAt().plusHours(48))) throw ApplicationService.deadline("补报期限已结束");
        if (received.isBefore(row.endAt())) throw ApiException.conflict("班次结束后才可提交补报");
        LocalDateTime occurred = WireValues.utc(input.occurredAt());
        if (occurred.isAfter(received) || occurred.isBefore(row.startAt().minusMinutes(30))
                || occurred.isAfter(row.endAt().plusHours(1))) throw ApiException.invalid("occurredAt", "请提交该班次的实际出勤时间");
        if (alreadyRecorded(row, input.action())) throw ApiException.conflict("该动作已有有效考勤");
        assertOrder(row, input.action(), occurred);
        try {
            mapper.makeup(row.id(), actor.accountId(), input.action(), occurred, input.reason().strip(), received);
        } catch (DuplicateKeyException duplicate) {
            throw ApiException.duplicate("该动作已有待核实的补报");
        }
        long id = mapper.lastInsertId();
        for (long member : recruitment.activeUnitMembers(row.unitId())) {
            notices.send(member, "makeup:" + id, "MAKEUP_REVIEW", "考勤补报待核实", "本单位收到考勤补报", "ATTENDANCE", row.assignmentId());
        }
        if ("NEEDS_REVIEW".equals(row.status())) {
            changeTimes(row, row.verifiedInAt(), row.verifiedOutAt(), received);
        }
        audit.success(actor, "ATTENDANCE_MAKEUP", "ATTENDANCE", row.assignmentId());
        return makeupView(required(mapper.studentMakeup(id, student)));
    }

    @Transactional(readOnly = true)
    public PageResponse<AttendanceDto.MakeupRequest> makeups(SessionPrincipal actor, AttendanceQuery query) {
        long unit = RecruitmentAccess.employer(actor, EMPLOYER);
        Long shift = query.getShiftId() == null ? null : WireValues.id(query.getShiftId());
        var result = mapper.makeups(unit, shift, query.getStatus(), query.getPageSize(), query.offset()).stream()
                .map(AttendanceService::makeupView).toList();
        return new PageResponse<>(result, query.getPage(), query.getPageSize(), mapper.countMakeups(unit, shift, query.getStatus()));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public AttendanceDto.MakeupResult review(SessionPrincipal actor, String key, AttendanceDto.Decision input) {
        long unit = RecruitmentAccess.employer(actor, EMPLOYER);
        var initial = required(mapper.employerMakeup(WireValues.id(key), unit));
        placement.lockStudent(initial.studentId());
        var candidate = required(mapper.employerCase(initial.assignmentId(), unit));
        lockCase(candidate);
        var row = required(mapper.employerCase(candidate.assignmentId(), unit));
        var item = required(mapper.employerMakeup(initial.id(), unit));
        checkActive(row);
        if (!"PENDING".equals(item.status())) throw ApiException.conflict("该补报已核实");
        boolean approve = "APPROVE".equals(input.decision());
        String reason = input.reason() == null ? null : input.reason().strip();
        if (!approve && (reason == null || reason.isEmpty())) throw ApiException.invalid("reason", "请填写驳回原因");
        var now = posts.now();
        if (approve) {
            if (alreadyRecorded(row, item.action())) throw ApiException.conflict("该动作已有有效考勤");
            assertOrder(row, item.action(), item.occurredAt());
            var inAt = IN.equals(item.action()) ? item.occurredAt() : row.verifiedInAt();
            var outAt = IN.equals(item.action()) ? row.verifiedOutAt() : item.occurredAt();
            changeTimes(row, inAt, outAt, now);
        }
        if (mapper.review(item.id(), approve ? "APPROVED" : "REJECTED", actor.accountId(), now, reason) != 1)
            throw ApiException.conflict("补报状态已变更");
        var current = required(mapper.employerCase(row.assignmentId(), unit));
        work.generate(current, now);
        audit.success(actor, "ATTENDANCE_MAKEUP_REVIEW", "ATTENDANCE", row.assignmentId());
        notices.send(row.userId(), "makeup-review:" + item.id(), "MAKEUP_RESULT", "考勤补报结果",
                approve ? "考勤补报已核实" : "考勤补报未通过，可查看原因", "ATTENDANCE", row.assignmentId());
        return new AttendanceDto.MakeupResult(makeupView(required(mapper.employerMakeup(item.id(), unit))), view(current, true));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public AttendanceDto.Attendance noShow(SessionPrincipal actor, String key, String reason) {
        long unit = RecruitmentAccess.employer(actor, EMPLOYER);
        var initial = required(mapper.employerCase(WireValues.id(key), unit));
        placement.lockStudent(initial.studentId());
        lockCase(initial);
        var row = required(mapper.employerCase(initial.assignmentId(), unit));
        var now = posts.now();
        if ("NO_SHOW".equals(row.status())) return view(row, true);
        checkActive(row);
        if (now.isBefore(row.endAt().plusHours(48)) || row.verifiedInAt() != null || row.verifiedOutAt() != null
                || mapper.caseMakeups(row.id()).stream().anyMatch(item -> "PENDING".equals(item.status())))
            throw ApiException.conflict("补报窗口尚未结束，或已有考勤待核实");
        mapper.noShow(row.id(), actor.accountId(), now, reason.strip());
        var updated = required(mapper.employerCase(row.assignmentId(), unit));
        work.generate(updated, now);
        audit.success(actor, "ATTENDANCE_NO_SHOW", "ATTENDANCE", row.assignmentId());
        return view(updated, true);
    }

    public List<Case> dueCases() { return mapper.missingDue(posts.now()); }

    @Transactional(readOnly = true)
    public AttendanceDto.Attendance studentDetail(SessionPrincipal actor, String key) {
        long student = access.student(actor, STUDENT);
        return view(required(mapper.studentCase(WireValues.id(key), student)), false);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void markMissing(Case initial) {
        placement.lockStudent(initial.studentId());
        lockCase(initial);
        var row = required(mapper.studentCase(initial.assignmentId(), initial.studentId()));
        var now = posts.now();
        if (!"ACTIVE".equals(row.assignmentStatus()) || !List.of("PENDING", "PARTIAL").contains(row.status())
                || !now.isAfter(row.endAt().plusHours(1))) return;
        changeTimes(row, row.verifiedInAt(), row.verifiedOutAt(), now);
        if (row.verifiedOutAt() == null) notices.send(row.userId(), "missing-out:" + row.id(), "ATTENDANCE_MISSING_OUT",
                "班次缺少签退", "请在补报期内核对考勤并提交补报", "ATTENDANCE", row.assignmentId());
        audit.system("ATTENDANCE_MARK_MISSING", "ATTENDANCE", row.assignmentId());
    }

    private void lockCase(Case row) {
        months.lock(row.studentId(), BusinessTime.months(row.startAt(), row.endAt()));
        posts.lockPost(row.postId(), row.unitId());
        applications.lockShift(row.postId(), row.shiftId());
        required(mapper.lock(row.assignmentId()));
    }

    private void changeTimes(Case row, LocalDateTime inAt, LocalDateTime outAt, LocalDateTime now) {
        boolean finished = now.isAfter(row.endAt().plusHours(1));
        String status = inAt != null && outAt != null ? "VERIFIED" : finished ? "NEEDS_REVIEW"
                : inAt == null && outAt == null ? "PENDING" : "PARTIAL";
        mapper.update(row.id(), status, inAt, outAt, inAt != null && inAt.isAfter(row.startAt()),
                outAt != null && outAt.isBefore(row.endAt()), finished && inAt == null, finished && outAt == null);
    }

    private static boolean window(Case row, String action, LocalDateTime now) {
        if ("VOID".equals(row.status()) || "NO_SHOW".equals(row.status()) || alreadyRecorded(row, action)) return false;
        if (IN.equals(action)) {
            return !now.isBefore(row.startAt().minusMinutes(30)) && now.isBefore(row.endAt())
                    && (row.verifiedOutAt() == null || now.isBefore(row.verifiedOutAt()));
        }
        return !now.isAfter(row.endAt().plusHours(1))
                && (row.verifiedInAt() == null ? !now.isBefore(row.startAt()) : now.isAfter(row.verifiedInAt()));
    }

    private static void checkActive(Case row) {
        if (!"ACTIVE".equals(row.assignmentStatus()) || "VOID".equals(row.status()) || "NO_SHOW".equals(row.status()))
            throw ApiException.conflict("排班或考勤当前不可核实");
    }

    private static boolean alreadyRecorded(Case row, String action) {
        return IN.equals(action) ? row.verifiedInAt() != null : row.verifiedOutAt() != null;
    }

    private static void assertOrder(Case row, String action, LocalDateTime time) {
        if (IN.equals(action) && row.verifiedOutAt() != null && !time.isBefore(row.verifiedOutAt())
                || !IN.equals(action) && row.verifiedInAt() != null && !time.isAfter(row.verifiedInAt()))
            throw ApiException.invalid("occurredAt", "签到时间须早于签退时间");
    }

    private LocationRow location(String value) {
        try {
            byte[] decoded = Base64.getUrlDecoder().decode(value);
            var location = decoded.length == 24 ? locations.activeToken(decoded) : null;
            if (location != null && Base64.getUrlEncoder().withoutPadding().encodeToString(decoded).equals(value)) return location;
        } catch (IllegalArgumentException invalid) {
            // Malformed, deactivated and unknown codes use the same error.
        }
        throw ApiException.conflict("QR_UNAVAILABLE", "地点二维码不可用", null);
    }

    private static byte[] uuid(String value) {
        try {
            UUID id = UUID.fromString(value);
            if (id.toString().equalsIgnoreCase(value))
                return ByteBuffer.allocate(16).putLong(id.getMostSignificantBits()).putLong(id.getLeastSignificantBits()).array();
        } catch (IllegalArgumentException ignored) {}
        throw ApiException.invalid("requestId", "打卡请求编号须为 UUID");
    }

    private static byte[] digest(String token, String action, Long assignment) {
        try {
            return MessageDigest.getInstance("SHA-256").digest((token + "\n" + action + "\n" + assignment)
                    .getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException failure) {
            throw new IllegalStateException(failure);
        }
    }

    private AttendanceDto.Checked checked(Case row, String action, LocalDateTime time) {
        return new AttendanceDto.Checked(view(row, false), action, WireValues.responseTime(time));
    }

    private AttendanceDto.Attendance view(Case row, boolean employer) {
        var flags = new ArrayList<String>();
        if (row.late()) flags.add("LATE");
        if (row.earlyLeave()) flags.add("EARLY_LEAVE");
        if (row.missingIn()) flags.add("MISSING_IN");
        if (row.missingOut()) flags.add("MISSING_OUT");
        return new AttendanceDto.Attendance(Long.toString(row.assignmentId()), Long.toString(row.shiftId()),
                Long.toString(row.studentId()), WireValues.responseTime(row.startAt()), WireValues.responseTime(row.endAt()),
                WireValues.responseTime(row.checkInAt()), WireValues.responseTime(row.checkOutAt()),
                WireValues.responseTime(row.verifiedInAt()), WireValues.responseTime(row.verifiedOutAt()),
                WireValues.responseTime(row.endAt().plusHours(48)), row.status(), flags,
                mapper.caseMakeups(row.id()).stream().map(AttendanceService::makeupView).toList(), employer ? row.realName() : null);
    }

    private static AttendanceDto.Candidate candidate(Case row) {
        return new AttendanceDto.Candidate(Long.toString(row.assignmentId()), Long.toString(row.shiftId()), row.postTitle(),
                WireValues.responseTime(row.startAt()), WireValues.responseTime(row.endAt()), row.locationName());
    }

    private static AttendanceDto.MakeupRequest makeupView(Makeup row) {
        return new AttendanceDto.MakeupRequest(Long.toString(row.id()), Long.toString(row.assignmentId()), row.action(),
                WireValues.responseTime(row.occurredAt()), row.reason(), row.status(), WireValues.responseTime(row.submittedAt()),
                row.reviewNote(), WireValues.responseTime(row.reviewedAt()));
    }

    private static ApiException noMatch() { return ApiException.conflict("ATTENDANCE_NO_MATCH", "当前没有可打卡的排班", null); }

    private static <T> T required(T value) {
        if (value == null) throw ApiException.notFound();
        return value;
    }
}
