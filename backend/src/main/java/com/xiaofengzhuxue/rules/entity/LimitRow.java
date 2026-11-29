package com.xiaofengzhuxue.rules.entity;

import java.time.LocalDate;

public record LimitRow(long id, LocalDate effectiveMonth, int limitMinutes) {}
