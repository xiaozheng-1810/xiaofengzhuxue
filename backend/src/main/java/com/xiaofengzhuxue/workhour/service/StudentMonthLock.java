package com.xiaofengzhuxue.workhour.service;

import com.xiaofengzhuxue.common.api.ApiException;
import com.xiaofengzhuxue.rules.mapper.BusinessRulesMapper;
import com.xiaofengzhuxue.workhour.entity.MonthRow;
import com.xiaofengzhuxue.workhour.mapper.StudentMonthMapper;
import java.time.YearMonth;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.stereotype.Component;

@Component
public class StudentMonthLock {
    private final StudentMonthMapper months;
    private final BusinessRulesMapper rules;

    public StudentMonthLock(StudentMonthMapper months, BusinessRulesMapper rules) {
        this.months = months;
        this.rules = rules;
    }

    public Map<YearMonth, MonthRow> lock(long student, Collection<YearMonth> requested) {
        Map<YearMonth, MonthRow> result = new LinkedHashMap<>();
        requested.stream().distinct().sorted().forEach(month -> {
            months.ensure(student, month.atDay(1));
            result.put(month, months.lock(student, month.atDay(1)));
        });
        return result;
    }

    public MonthRow freezeLimit(MonthRow row) {
        if (row.limitRuleId() != null) return row;
        var rule = rules.effectiveLimit(row.workMonth());
        if (rule == null) throw ApiException.conflict("请先配置该月份适用的月工时上限");
        months.freeze(row.id(), rule.id(), rule.limitMinutes());
        return months.lock(row.studentId(), row.workMonth());
    }
}
