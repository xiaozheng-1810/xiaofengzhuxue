package com.xiaofengzhuxue.dashboard.dto;

import com.xiaofengzhuxue.recruitment.dto.ApplicationDto.MyShift;
import com.xiaofengzhuxue.recruitment.dto.RecruitmentDto.Shift;
import java.time.LocalDate;
import java.util.List;

public final class DashboardDto {
    private DashboardDto() {}

    public record Todo(String type, long count) {}
    public record Student(LocalDate today, List<MyShift> shifts, List<Todo> todos, long unreadMessages) {}
    public record Employer(LocalDate today, List<Shift> shifts, long vacancyCount, long activePostCount,
                           List<Todo> todos, long unreadMessages) {}
    public record Center(List<Todo> todos) {}
}
