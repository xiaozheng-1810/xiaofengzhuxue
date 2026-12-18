package com.xiaofengzhuxue.report.mapper;

import com.xiaofengzhuxue.common.api.WireValues;
import com.xiaofengzhuxue.report.dto.ReportDto.Row;
import com.xiaofengzhuxue.report.dto.ReportDto.Summary;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class ReportMapper {
    private static final String LOCKED = """
            SELECT w.unit_id, w.student_id, s.id AS shift_id, s.post_id, r.actual_minutes, r.payable_minutes
            FROM work_hour w
            JOIN shift_assignment a ON a.id = w.assignment_id
            JOIN job_shift s ON s.id = a.shift_id
            JOIN work_hour_revision r ON r.id = (
                SELECT x.id FROM work_hour_revision x WHERE x.work_hour_id = w.id AND x.status = 'LOCKED'
                ORDER BY x.revision_no DESC LIMIT 1)
            WHERE w.work_month = :month AND (:unit IS NULL OR w.unit_id = :unit)
              AND (:post IS NULL OR s.post_id = :post) AND (:student IS NULL OR w.student_id = :student)
            """;
    private static final String STUDENT_HOURS = """
            SELECT u.id AS unit_id, u.name AS unit_name, p.id AS post_id, p.title AS post_title,
                st.id AS student_id, st.real_name AS student_name, NULL AS shift_id, NULL AS start_at, NULL AS end_at,
                NULL AS hired_count, SUM(l.actual_minutes) AS verified_minutes, SUM(l.payable_minutes) AS payable_minutes,
                NULL AS wages, NULL AS subsidy_amount
            FROM (%s) l
            JOIN employer_unit u ON u.id = l.unit_id
            JOIN job_post p ON p.id = l.post_id
            JOIN student st ON st.id = l.student_id
            GROUP BY u.id, u.name, p.id, p.title, st.id, st.real_name
            """.formatted(LOCKED);
    private static final String UNIT_EMPLOYMENT = """
            SELECT u.id AS unit_id, u.name AS unit_name, p.id AS post_id, p.title AS post_title,
                NULL AS student_id, NULL AS student_name, s.id AS shift_id, s.start_at, s.end_at,
                (SELECT COUNT(*) FROM shift_assignment a
                    WHERE a.shift_id = s.id AND a.status = 'ACTIVE'
                    AND (:student IS NULL OR a.student_id = :student)) AS hired_count,
                COALESCE(l.minutes, 0) AS verified_minutes, NULL AS payable_minutes,
                NULL AS wages, NULL AS subsidy_amount
            FROM job_shift s
            JOIN job_post p ON p.id = s.post_id
            JOIN employer_unit u ON u.id = p.unit_id
            LEFT JOIN (SELECT shift_id, SUM(actual_minutes) AS minutes FROM (%s) scoped GROUP BY shift_id) l
                ON l.shift_id = s.id
            WHERE s.start_at < :toTime AND s.end_at > :fromTime AND s.status = 'SCHEDULED'
              AND (:unit IS NULL OR p.unit_id = :unit) AND (:post IS NULL OR p.id = :post)
              AND (:student IS NULL OR EXISTS (SELECT 1 FROM shift_assignment a
                  WHERE a.shift_id = s.id AND a.student_id = :student AND a.status = 'ACTIVE'))
            """.formatted(LOCKED);
    private static final String REMUNERATION = """
            SELECT i.unit_id, i.unit_name_snapshot AS unit_name, i.post_id, i.post_title_snapshot AS post_title,
                NULL AS student_id, NULL AS student_name, NULL AS shift_id, NULL AS start_at, NULL AS end_at,
                NULL AS hired_count, NULL AS verified_minutes,
                SUM(COALESCE(CAST(d.after_json->>'$.payableMinutes' AS SIGNED), i.payable_minutes)) AS payable_minutes,
                SUM(COALESCE(CAST(d.after_json->>'$.wages' AS DECIMAL(12,2)), i.wage_amount)) AS wages,
                SUM(COALESCE(CAST(d.after_json->>'$.subsidyAmount' AS DECIMAL(12,2)), i.subsidy_amount)) AS subsidy_amount
            FROM settlement_bill b
            JOIN settlement_posting sp ON sp.bill_id = b.id AND sp.status IN ('PUBLISHED', 'FINALIZED')
            JOIN settlement_item i ON i.posting_id = sp.id
            LEFT JOIN settlement_adjustment d ON d.id = (
                SELECT x.id FROM settlement_adjustment x
                JOIN settlement_appeal a ON a.id = x.appeal_id WHERE a.item_id = i.id ORDER BY x.id DESC LIMIT 1)
            WHERE b.work_month = :month AND (:unit IS NULL OR i.unit_id = :unit)
              AND (:post IS NULL OR i.post_id = :post) AND (:student IS NULL OR b.student_id = :student)
            GROUP BY i.unit_id, i.unit_name_snapshot, i.post_id, i.post_title_snapshot
            """;

    public enum Type {
        STUDENT(STUDENT_HOURS), UNIT(UNIT_EMPLOYMENT), REMUNERATION(ReportMapper.REMUNERATION);

        private final String source;
        Type(String source) { this.source = source; }
    }

    public record Filter(LocalDate month, LocalDateTime fromTime, LocalDateTime toTime,
                         Long unit, Long post, Long student) {
        MapSqlParameterSource parameters() {
            return new MapSqlParameterSource().addValue("month", month).addValue("fromTime", fromTime)
                    .addValue("toTime", toTime).addValue("unit", unit).addValue("post", post).addValue("student", student);
        }
    }

    public record Totals(long count, Summary summary) {}

    private final NamedParameterJdbcTemplate jdbc;

    public ReportMapper(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<Row> rows(Type type, Filter filter, Integer limit, long offset) {
        String sql = "SELECT * FROM (" + type.source + ") report_rows "
                + "ORDER BY unit_id, post_id, student_id, shift_id, unit_name, post_title";
        var params = filter.parameters();
        if (limit != null) {
            sql += " LIMIT :limit OFFSET :offset";
            params.addValue("limit", limit).addValue("offset", offset);
        }
        return jdbc.query(sql, params, (rs, index) -> {
            var wages = rs.getBigDecimal("wages");
            var subsidy = rs.getBigDecimal("subsidy_amount");
            return new Row(rs.getString("unit_id"), rs.getString("unit_name"), rs.getString("post_id"),
                    rs.getString("post_title"), rs.getString("student_id"), rs.getString("student_name"),
                    rs.getString("shift_id"), time(rs, "start_at"), time(rs, "end_at"),
                    rs.getObject("hired_count", Long.class), rs.getObject("verified_minutes", Long.class),
                    rs.getObject("payable_minutes", Long.class), money(wages), money(subsidy),
                    wages == null ? null : money(wages.add(subsidy)));
        });
    }

    public Totals totals(Type type, Filter filter) {
        String sql = """
                SELECT COUNT(*) AS row_count, COALESCE(SUM(hired_count), 0) AS hired_count,
                    COALESCE(SUM(verified_minutes), 0) AS verified_minutes,
                    COALESCE(SUM(payable_minutes), 0) AS payable_minutes, COALESCE(SUM(wages), 0) AS wages,
                    COALESCE(SUM(subsidy_amount), 0) AS subsidy_amount
                FROM (%s) report_rows
                """.formatted(type.source);
        return jdbc.queryForObject(sql, filter.parameters(), (rs, index) -> {
            var wages = rs.getBigDecimal("wages");
            var subsidy = rs.getBigDecimal("subsidy_amount");
            return new Totals(rs.getLong("row_count"), new Summary(rs.getLong("hired_count"),
                    rs.getLong("verified_minutes"), rs.getLong("payable_minutes"),
                    money(wages), money(subsidy), money(wages.add(subsidy))));
        });
    }

    private static java.time.OffsetDateTime time(ResultSet rs, String field) throws SQLException {
        return WireValues.responseTime(rs.getObject(field, LocalDateTime.class));
    }

    private static String money(BigDecimal amount) {
        return amount == null ? null : amount.setScale(2, RoundingMode.UNNECESSARY).toPlainString();
    }
}
