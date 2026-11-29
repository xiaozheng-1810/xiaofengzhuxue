package com.xiaofengzhuxue.workhour.entity;

import java.time.LocalDate;
import java.time.LocalDateTime;

public final class OvertimeRows {
    private OvertimeRows() {}
    public record Case(long id, long studentMonthId, long studentId, long unitId, LocalDate workMonth, int limitMinutes,
                       int roundNo, String status, Long submittedById, LocalDateTime submittedAt) {}
    public record Decision(long workHoursId, long workRevisionId, long shiftId, int actualMinutes,
                           int finalPayableMinutes, int approvedExcessMinutes, String policyNote) {}
}
