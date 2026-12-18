package com.xiaofengzhuxue.report.service.impl;

import com.xiaofengzhuxue.audit.service.OperationAudit;
import com.xiaofengzhuxue.common.api.ApiException;
import com.xiaofengzhuxue.common.api.PageResponse;
import com.xiaofengzhuxue.common.api.WireValues;
import com.xiaofengzhuxue.common.web.BusinessTime;
import com.xiaofengzhuxue.common.web.XlsxWorkbook;
import com.xiaofengzhuxue.identity.service.SessionPrincipal;
import com.xiaofengzhuxue.report.dto.ReportDto.Report;
import com.xiaofengzhuxue.report.dto.ReportDto.Row;
import com.xiaofengzhuxue.report.dto.ReportQuery;
import com.xiaofengzhuxue.report.mapper.ReportMapper;
import com.xiaofengzhuxue.report.mapper.ReportMapper.Filter;
import com.xiaofengzhuxue.report.mapper.ReportMapper.Type;
import com.xiaofengzhuxue.report.service.ReportService;
import com.xiaofengzhuxue.rules.service.BusinessRulesService;
import java.time.Clock;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ReportServiceImpl implements ReportService {
    private final ReportMapper mapper;
    private final OperationAudit audit;
    private final Clock clock;

    public ReportServiceImpl(ReportMapper mapper, OperationAudit audit, Clock clock) {
        this.mapper = mapper;
        this.audit = audit;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public Report query(SessionPrincipal actor, String reportType, ReportQuery query) {
        authorize(actor);
        Type type = type(reportType);
        Filter filter = filter(query);
        var totals = mapper.totals(type, filter);
        var rows = mapper.rows(type, filter, query.getPageSize(), query.offset());
        return new Report(YearMonth.from(filter.month()).toString(), totals.summary(),
                new PageResponse<>(rows, query.getPage(), query.getPageSize(), totals.count()));
    }

    @Override
    @Transactional
    public byte[] export(SessionPrincipal actor, String reportType, ReportQuery query) {
        authorize(actor);
        Type type = type(reportType);
        Filter filter = filter(query);
        String month = YearMonth.from(filter.month()).toString();
        var rows = new ArrayList<List<String>>();
        rows.add(switch (type) {
            case STUDENT -> List.of("月份", "单位", "岗位", "学生", "核定分钟", "计薪分钟");
            case UNIT -> List.of("月份", "单位", "岗位", "班次编号", "开始时间", "结束时间", "录用人数", "核定分钟");
            case REMUNERATION -> List.of("月份", "单位", "岗位", "计薪分钟", "工时酬金（元）", "补贴（元）", "合计（元）");
        });
        for (Row row : mapper.rows(type, filter, null, 0)) {
            var line = new ArrayList<>(List.of(month, row.unitName(), row.postTitle()));
            line.addAll(switch (type) {
                case STUDENT -> List.of(row.studentName(), row.verifiedMinutes().toString(), row.payableMinutes().toString());
                case UNIT -> List.of(row.shiftId(), row.startAt().toString(), row.endAt().toString(),
                        row.hiredCount().toString(), row.verifiedMinutes().toString());
                case REMUNERATION -> List.of(row.payableMinutes().toString(), row.wages(), row.subsidyAmount(), row.amount());
            });
            rows.add(line);
        }
        byte[] file = XlsxWorkbook.build(switch (type) {
            case STUDENT -> "学生工时台账";
            case UNIT -> "单位用工统计";
            case REMUNERATION -> "酬金支出报表";
        }, rows);
        audit.success(actor, "REPORT_EXPORT_" + type.name(), "REPORT", null);
        return file;
    }

    private static void authorize(SessionPrincipal actor) {
        actor.requirePermission("CENTER", "center.settlement", "CAMPUS");
    }

    private Filter filter(ReportQuery query) {
        YearMonth month = query.getMonth() == null ? YearMonth.now(clock.withZone(WireValues.BUSINESS_ZONE))
                : BusinessRulesService.parseMonth(query.getMonth());
        return new Filter(month.atDay(1), BusinessTime.beginning(month), BusinessTime.beginning(month.plusMonths(1)),
                optionalId(query.getUnitId()), optionalId(query.getPostId()), optionalId(query.getStudentId()));
    }

    private static Long optionalId(String value) {
        return value == null ? null : WireValues.id(value);
    }

    private static Type type(String value) {
        return switch (value) {
            case "student-work-hours" -> Type.STUDENT;
            case "unit-employment" -> Type.UNIT;
            case "remuneration" -> Type.REMUNERATION;
            default -> throw ApiException.notFound();
        };
    }
}
