package com.xiaofengzhuxue.rules.entity;

import java.math.BigDecimal;

public record RateRow(long id, String rateCode, int revisionNo, String label, BigDecimal hourlyRate, String status) {}
