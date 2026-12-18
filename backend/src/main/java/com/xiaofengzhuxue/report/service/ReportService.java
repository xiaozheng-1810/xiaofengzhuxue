package com.xiaofengzhuxue.report.service;

import com.xiaofengzhuxue.identity.service.SessionPrincipal;
import com.xiaofengzhuxue.report.dto.ReportDto.Report;
import com.xiaofengzhuxue.report.dto.ReportQuery;

public interface ReportService {
    Report query(SessionPrincipal actor, String reportType, ReportQuery query);
    byte[] export(SessionPrincipal actor, String reportType, ReportQuery query);
}
