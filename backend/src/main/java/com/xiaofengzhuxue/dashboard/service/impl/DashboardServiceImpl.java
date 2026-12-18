package com.xiaofengzhuxue.dashboard.service.impl;

import com.xiaofengzhuxue.attendance.mapper.AttendanceMapper;
import com.xiaofengzhuxue.common.api.ApiException;
import com.xiaofengzhuxue.common.api.PageQuery;
import com.xiaofengzhuxue.common.api.PageResponse;
import com.xiaofengzhuxue.common.api.WireValues;
import com.xiaofengzhuxue.dashboard.dto.DashboardDto;
import com.xiaofengzhuxue.dashboard.dto.DashboardDto.Todo;
import com.xiaofengzhuxue.dashboard.mapper.DashboardMapper;
import com.xiaofengzhuxue.dashboard.service.DashboardService;
import com.xiaofengzhuxue.identity.service.SessionPrincipal;
import com.xiaofengzhuxue.notice.mapper.NoticeMapper;
import com.xiaofengzhuxue.qualification.mapper.QualificationMapper;
import com.xiaofengzhuxue.recruitment.dto.ApplicationQuery;
import com.xiaofengzhuxue.recruitment.dto.RecruitmentDto.Shift;
import com.xiaofengzhuxue.recruitment.dto.RecruitmentQuery;
import com.xiaofengzhuxue.recruitment.mapper.ApplicationMapper;
import com.xiaofengzhuxue.recruitment.mapper.PlacementMapper;
import com.xiaofengzhuxue.recruitment.mapper.RecruitmentMapper;
import com.xiaofengzhuxue.recruitment.service.ApplicationService;
import com.xiaofengzhuxue.recruitment.service.JobPostService;
import com.xiaofengzhuxue.recruitment.service.RecruitmentAccess;
import com.xiaofengzhuxue.settlement.mapper.SettlementMapper;
import com.xiaofengzhuxue.workhour.mapper.OvertimeMapper;
import com.xiaofengzhuxue.workhour.mapper.WorkMapper;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class DashboardServiceImpl implements DashboardService {
    private final Clock clock;
    private final RecruitmentAccess access;
    private final ApplicationService applications;
    private final JobPostService posts;
    private final DashboardMapper dashboard;
    private final ApplicationMapper applicationRows;
    private final RecruitmentMapper recruitment;
    private final PlacementMapper placement;
    private final AttendanceMapper attendance;
    private final WorkMapper hours;
    private final OvertimeMapper overtime;
    private final SettlementMapper settlement;
    private final QualificationMapper qualification;
    private final NoticeMapper notices;

    public DashboardServiceImpl(Clock clock, RecruitmentAccess access, ApplicationService applications,
                                JobPostService posts, DashboardMapper dashboard, ApplicationMapper applicationRows,
                                RecruitmentMapper recruitment, PlacementMapper placement, AttendanceMapper attendance,
                                WorkMapper hours, OvertimeMapper overtime, SettlementMapper settlement,
                                QualificationMapper qualification, NoticeMapper notices) {
        this.clock = clock;
        this.access = access;
        this.applications = applications;
        this.posts = posts;
        this.dashboard = dashboard;
        this.applicationRows = applicationRows;
        this.recruitment = recruitment;
        this.placement = placement;
        this.attendance = attendance;
        this.hours = hours;
        this.overtime = overtime;
        this.settlement = settlement;
        this.qualification = qualification;
        this.notices = notices;
    }

    @Override
    public DashboardDto.Student student(SessionPrincipal actor) {
        long student = access.student(actor, "student.recruitment");
        LocalDateTime now = LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
        LocalDate today = now.atOffset(ZoneOffset.UTC).atZoneSameInstant(WireValues.BUSINESS_ZONE).toLocalDate();
        var shifts = allToday(new ApplicationQuery(), today, query -> applications.myShifts(actor, query))
                .stream().filter(item -> item.assignment() != null
                        && List.of("ACTIVE", "COMPLETED").contains(item.assignment().status())).toList();
        var todos = new ArrayList<Todo>();
        todos.add(new Todo("WAITLIST_INVITATION", applicationRows.countInvitations(student, null, null, "PENDING", now)));
        todos.add(new Todo("SHIFT_CHANGE", placement.countChanges(student, null, null, "PENDING", now)));
        if (actor.hasPermission("STUDENT", "student.work-hours", "SELF")) {
            todos.add(new Todo("WORK_HOURS_CONFIRM", hours.count(student, null, null, null, "PENDING_STUDENT")));
        }
        return new DashboardDto.Student(today, shifts, todos, notices.count(actor.accountId(), true, null));
    }

    @Override
    public DashboardDto.Employer employer(SessionPrincipal actor) {
        long unit = RecruitmentAccess.employer(actor, "employer.recruitment");
        LocalDateTime now = LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
        LocalDate today = now.atOffset(ZoneOffset.UTC).atZoneSameInstant(WireValues.BUSINESS_ZONE).toLocalDate();
        var shifts = allToday(new RecruitmentQuery(), today, query -> posts.shifts(actor, query));
        long vacancies = shifts.stream().filter(shift -> "OPEN".equals(shift.status()))
                .mapToLong(Shift::remainingSeats).sum();
        var todos = new ArrayList<Todo>();
        todos.add(new Todo("APPLICATION", dashboard.candidates(unit, "PENDING", now)));
        todos.add(new Todo("WAITLIST", dashboard.candidates(unit, "WAITLISTED", now)));
        todos.add(new Todo("LEAVE_REVIEW", placement.countLeaves(unit, null, "PENDING")));
        todos.add(new Todo("SHIFT_CHANGE", placement.countChanges(null, unit, null, "PENDING", now)));
        if (actor.hasPermission("EMPLOYER", "employer.attendance", "OWN_UNIT")) {
            todos.add(new Todo("MAKEUP_REVIEW", attendance.countMakeups(unit, null, "PENDING")));
        }
        if (actor.hasPermission("EMPLOYER", "employer.work-hours", "OWN_UNIT")) {
            todos.add(new Todo("WORK_HOURS_AUDIT", hours.count(null, unit, null, null, "PENDING_UNIT")));
            todos.add(new Todo("OVERTIME", overtime.count(unit, null, "PENDING")));
        }
        if (actor.hasPermission("EMPLOYER", "employer.settlement", "OWN_UNIT")) {
            todos.add(new Todo("APPEAL_UNIT_REVIEW", settlement.countAppeals(null, unit, null, "PENDING_UNIT", null)));
        }
        return new DashboardDto.Employer(today, shifts, vacancies,
                recruitment.countEmployerPosts(unit, "PUBLISHED", null), todos, notices.count(actor.accountId(), true, null));
    }

    @Override
    public PageResponse<Shift> todoShifts(SessionPrincipal actor, String todo, PageQuery query) {
        long unit = RecruitmentAccess.employer(actor, "employer.recruitment");
        if (!List.of("APPLICATION", "WAITLIST", "LEAVE_REVIEW", "SHIFT_CHANGE", "MAKEUP_REVIEW").contains(todo)) {
            throw ApiException.invalid("todo", "请选择有效的班次待办");
        }
        if ("MAKEUP_REVIEW".equals(todo)) RecruitmentAccess.employer(actor, "employer.attendance");
        var now = posts.now();
        var rows = dashboard.todoShifts(unit, todo, now, query.getPageSize(), query.offset()).stream()
                .map(row -> JobPostService.shiftView(row, recruitment.employerPost(row.postId(), unit).status(), now))
                .toList();
        return new PageResponse<>(rows, query.getPage(), query.getPageSize(), dashboard.countTodoShifts(unit, todo, now));
    }

    @Override
    public DashboardDto.Center center(SessionPrincipal actor) {
        var todos = new ArrayList<Todo>();
        if (actor.hasPermission("CENTER", "center.qualification", "CAMPUS")) {
            todos.add(new Todo("STUDENT_QUALIFICATION", qualification.count("STUDENT", "PENDING")));
            todos.add(new Todo("EMPLOYER_QUALIFICATION", qualification.count("EMPLOYER", "PENDING")));
        }
        if (actor.hasPermission("CENTER", "center.recruitment", "CAMPUS")) {
            todos.add(new Todo("POST_REVIEW", recruitment.countReviews(null, "PENDING")));
        }
        if (actor.hasPermission("CENTER", "center.work-hours", "CAMPUS")) {
            todos.add(new Todo("WORK_HOURS_REVIEW", hours.count(null, null, null, null, "PENDING_CENTER")));
        }
        if (actor.hasPermission("CENTER", "center.settlement", "CAMPUS")) {
            todos.add(new Todo("SETTLEMENT_APPEAL", settlement.countAppeals(null, null, null, "PENDING_CENTER", null)));
        }
        if (todos.isEmpty()) throw ApiException.forbidden();
        return new DashboardDto.Center(todos);
    }

    private static <Q extends RecruitmentQuery, T> List<T> allToday(Q query, LocalDate date,
                                                                     Function<Q, PageResponse<T>> load) {
        query.setFrom(date.atStartOfDay(WireValues.BUSINESS_ZONE).toOffsetDateTime());
        query.setTo(date.plusDays(1).atStartOfDay(WireValues.BUSINESS_ZONE).toOffsetDateTime());
        query.setPageSize(100);
        var items = new ArrayList<T>();
        for (int page = 1; ; page++) {
            query.setPage(page);
            var result = load.apply(query);
            items.addAll(result.items());
            if (items.size() >= result.total() || result.items().isEmpty()) return items;
        }
    }
}
