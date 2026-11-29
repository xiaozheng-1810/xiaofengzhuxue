package com.xiaofengzhuxue.workhour.entity;

import java.time.LocalDate;

public record MonthRow(long id, long studentId, LocalDate workMonth, Long limitRuleId, Integer limitMinutes) {}
