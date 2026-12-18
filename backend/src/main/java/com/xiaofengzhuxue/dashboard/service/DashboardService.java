package com.xiaofengzhuxue.dashboard.service;

import com.xiaofengzhuxue.common.api.PageQuery;
import com.xiaofengzhuxue.common.api.PageResponse;
import com.xiaofengzhuxue.dashboard.dto.DashboardDto;
import com.xiaofengzhuxue.identity.service.SessionPrincipal;
import com.xiaofengzhuxue.recruitment.dto.RecruitmentDto.Shift;

public interface DashboardService {
    DashboardDto.Student student(SessionPrincipal actor);
    DashboardDto.Employer employer(SessionPrincipal actor);
    PageResponse<Shift> todoShifts(SessionPrincipal actor, String todo, PageQuery query);
    DashboardDto.Center center(SessionPrincipal actor);
}
