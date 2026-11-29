package com.xiaofengzhuxue.rules.mapper;

import com.xiaofengzhuxue.rules.entity.LimitRow;
import com.xiaofengzhuxue.rules.entity.RateRow;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.apache.ibatis.annotations.*;

@Mapper
public interface BusinessRulesMapper {
    @Select("SELECT id FROM sys_role WHERE role_code = 'CENTER' FOR UPDATE")
    Long lockConfiguration();

    @Select("""
            SELECT id, effective_month, limit_minutes FROM monthly_hour_limit
            WHERE effective_month <= #{month} ORDER BY effective_month DESC, id DESC LIMIT 1
            """)
    LimitRow effectiveLimit(@Param("month") LocalDate month);

    @Select("SELECT id, effective_month, limit_minutes FROM monthly_hour_limit WHERE effective_month = #{month}")
    LimitRow limitForMonth(@Param("month") LocalDate month);

    @Insert("""
            INSERT INTO monthly_hour_limit (effective_month, limit_minutes, configured_by_id)
            VALUES (#{month}, #{minutes}, #{actor}) AS new_limit ON DUPLICATE KEY UPDATE
                limit_minutes = new_limit.limit_minutes, configured_by_id = new_limit.configured_by_id
            """)
    void setLimit(@Param("month") LocalDate month, @Param("minutes") int minutes, @Param("actor") long actor);

    @Select("""
            SELECT id, rate_code, revision_no, label, hourly_rate, status FROM wage_rate w
            WHERE revision_no = (SELECT MAX(revision_no) FROM wage_rate x WHERE x.rate_code = w.rate_code)
            ORDER BY rate_code
            """)
    List<RateRow> rates();

    @Insert("""
            INSERT INTO wage_rate (rate_code, revision_no, label, hourly_rate, status, configured_by_id)
            VALUES (#{code}, #{revision}, #{label}, #{amount}, #{status}, #{actor})
            """)
    void appendRate(@Param("code") String code, @Param("revision") int revision, @Param("label") String label,
                    @Param("amount") BigDecimal amount, @Param("status") String status, @Param("actor") long actor);

    @Select("SELECT duration_hours FROM publication_policy ORDER BY configured_at DESC, id DESC LIMIT 1")
    int defaultAppealHours();

    @Insert("""
            INSERT INTO publication_policy (duration_hours, configured_by_id, configured_at)
            VALUES (#{hours}, #{actor}, UTC_TIMESTAMP(3))
            """)
    void appendAppealPeriod(@Param("hours") int hours, @Param("actor") long actor);
}
