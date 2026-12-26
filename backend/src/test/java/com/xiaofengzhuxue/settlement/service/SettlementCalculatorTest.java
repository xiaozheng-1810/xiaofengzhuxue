package com.xiaofengzhuxue.settlement.service;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class SettlementCalculatorTest {
    @Test
    void calculatesWholeAndFractionalHoursWithTwoDecimalRounding() {
        var rate = new BigDecimal("20.00");
        assertEquals(new BigDecimal("60.00"), SettlementCalculator.wages(180, rate));
        assertEquals(new BigDecimal("63.33"), SettlementCalculator.wages(190, rate));
        assertEquals(new BigDecimal("0.33"), SettlementCalculator.wages(1, rate));
        assertEquals(new BigDecimal("0.00"), SettlementCalculator.wages(0, rate));
    }

    @Test
    void groupedIncrementPreservesTheRoundedTotal() {
        var rate = new BigDecimal("20.00");
        var first = SettlementCalculator.wages(1, rate);
        var increment = SettlementCalculator.wages(2, rate).subtract(first);
        assertEquals(new BigDecimal("0.67"), first.add(increment));
    }
}
