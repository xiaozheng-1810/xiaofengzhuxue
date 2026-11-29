package com.xiaofengzhuxue.rules.service;

import com.xiaofengzhuxue.audit.service.OperationAudit;
import com.xiaofengzhuxue.common.api.ApiException;
import com.xiaofengzhuxue.common.api.WireValues;
import com.xiaofengzhuxue.identity.service.SessionPrincipal;
import com.xiaofengzhuxue.rules.dto.BusinessRules;
import com.xiaofengzhuxue.rules.entity.LimitRow;
import com.xiaofengzhuxue.rules.entity.RateRow;
import com.xiaofengzhuxue.rules.mapper.BusinessRulesMapper;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class BusinessRulesService {
    private final BusinessRulesMapper mapper;
    private final OperationAudit audit;
    private final Clock clock;

    public BusinessRulesService(BusinessRulesMapper mapper, OperationAudit audit, Clock clock) {
        this.mapper = mapper;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public BusinessRules get(SessionPrincipal actor, String month) {
        requireCenter(actor);
        return view(month == null ? currentMonth() : parseMonth(month));
    }

    @Transactional
    public BusinessRules setLimit(SessionPrincipal actor, BusinessRules.SetLimit input) {
        requireCenter(actor);
        mapper.lockConfiguration();
        YearMonth now = currentMonth();
        // The first configuration establishes the current rule. Later changes take effect next month.
        boolean established = mapper.effectiveLimit(now.atDay(1)) != null;
        YearMonth effective = established ? now.plusMonths(1) : now;
        mapper.setLimit(effective.atDay(1), input.limitMinutes(), actor.accountId());
        var row = mapper.limitForMonth(effective.atDay(1));
        audit.success(actor, "MONTHLY_HOUR_LIMIT_UPDATE", "MONTHLY_HOUR_LIMIT", row.id());
        return view(now);
    }

    @Transactional
    public BusinessRules setRates(SessionPrincipal actor, BusinessRules.SetRates input) {
        requireCenter(actor);
        Map<String, BusinessRules.Rate> requested = new LinkedHashMap<>();
        for (var rate : input.rates()) {
            money(rate.hourlyRate());
            if (requested.put(rate.code().strip(), rate) != null) {
                throw ApiException.invalid("rates", "时薪档位编码不能重复");
            }
        }
        mapper.lockConfiguration();
        var previous = mapper.rates().stream().collect(Collectors.toMap(RateRow::rateCode, Function.identity()));
        for (var entry : requested.entrySet()) {
            var rate = entry.getValue();
            var existing = previous.remove(entry.getKey());
            BigDecimal amount = money(rate.hourlyRate());
            String label = rate.label().strip();
            if (existing == null || !"ACTIVE".equals(existing.status())
                    || !label.equals(existing.label()) || amount.compareTo(existing.hourlyRate()) != 0) {
                mapper.appendRate(entry.getKey(), existing == null ? 1 : existing.revisionNo() + 1,
                        label, amount, "ACTIVE", actor.accountId());
            }
        }
        for (var removed : previous.values()) {
            if ("ACTIVE".equals(removed.status())) {
                mapper.appendRate(removed.rateCode(), removed.revisionNo() + 1, removed.label(),
                        removed.hourlyRate(), "DISABLED", actor.accountId());
            }
        }
        audit.success(actor, "WAGE_RATE_UPDATE", "BUSINESS_RULES", null);
        return view(currentMonth());
    }

    @Transactional
    public BusinessRules setAppealDays(SessionPrincipal actor, BusinessRules.SetAppealDays input) {
        requireCenter(actor);
        mapper.lockConfiguration();
        mapper.appendAppealPeriod(input.days() * 24, actor.accountId());
        audit.success(actor, "APPEAL_POLICY_UPDATE", "BUSINESS_RULES", null);
        return view(currentMonth());
    }

    private BusinessRules view(YearMonth month) {
        var rates = mapper.rates().stream().filter(row -> "ACTIVE".equals(row.status()))
                .map(row -> new BusinessRules.Rate(row.rateCode(), row.label(), row.hourlyRate().toPlainString()))
                .toList();
        return new BusinessRules(month.toString(), limit(mapper.effectiveLimit(month.atDay(1))),
                limit(mapper.limitForMonth(month.plusMonths(1).atDay(1))), rates, mapper.defaultAppealHours() / 24);
    }

    private YearMonth currentMonth() {
        return YearMonth.now(clock.withZone(WireValues.BUSINESS_ZONE));
    }

    private static BusinessRules.MonthLimit limit(LimitRow row) {
        return row == null ? null : new BusinessRules.MonthLimit(row.limitMinutes(), YearMonth.from(row.effectiveMonth()).toString());
    }

    public static YearMonth parseMonth(String value) {
        try {
            if (value != null && value.matches("[0-9]{4}-[0-9]{2}")) {
                YearMonth month = YearMonth.parse(value);
                if (month.getYear() >= 1000 && month.getYear() < 9999) return month;
            }
        } catch (DateTimeParseException ignored) {
            // Invalid dates use the ordinary field error.
        }
        throw ApiException.invalid("month", "月份须为 YYYY-MM");
    }

    public static BigDecimal money(String value) {
        if (value == null || !value.matches("[0-9]{1,10}\\.[0-9]{2}")) {
            throw ApiException.invalid("hourlyRate", "请填写两位小数的时薪");
        }
        BigDecimal number = new BigDecimal(value);
        if (number.signum() <= 0) throw ApiException.invalid("hourlyRate", "时薪须大于零");
        return number;
    }

    private static void requireCenter(SessionPrincipal actor) {
        actor.requirePermission("CENTER", "center.rules", "CAMPUS");
    }
}
