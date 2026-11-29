package com.xiaofengzhuxue.workhour.mapper;

import com.xiaofengzhuxue.workhour.entity.OvertimeRows.Case;
import com.xiaofengzhuxue.workhour.entity.OvertimeRows.Decision;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.*;

@Mapper
public interface OvertimeMapper {
    String COLUMNS = """
            SELECT c.id,c.student_month_id,m.student_id,c.unit_id,m.work_month,m.limit_minutes,c.round_no,
                   c.status,c.submitted_by_id,c.submitted_at
            FROM overtime_case c JOIN student_month m ON m.id=c.student_month_id
            """;
    String FILTER = """
            WHERE 1=1
            <if test="unit != null">AND c.unit_id=#{unit}</if>
            <if test="month != null">AND m.work_month=#{month}</if>
            <if test="status != null">AND c.status=#{status}</if>
            """;

    @Select("<script>"+COLUMNS+" WHERE c.id=#{id} <if test='unit != null'>AND c.unit_id=#{unit}</if></script>")
    Case find(@Param("id") long id,@Param("unit") Long unit);

    @Select("<script>"+COLUMNS+FILTER+" ORDER BY m.work_month DESC,c.id DESC LIMIT #{limit} OFFSET #{offset}</script>")
    List<Case> list(@Param("unit") Long unit,@Param("month") LocalDate month,@Param("status") String status,
                    @Param("limit") int limit,@Param("offset") long offset);

    @Select("<script>SELECT COUNT(*) FROM ("+COLUMNS+FILTER+") matched</script>")
    long count(@Param("unit") Long unit,@Param("month") LocalDate month,@Param("status") String status);

    @Select(COLUMNS+" WHERE c.student_month_id=#{id} AND c.round_no=#{round} ORDER BY c.unit_id")
    List<Case> round(@Param("id") long monthId,@Param("round") int round);

    @Select("SELECT COALESCE(MAX(round_no),0) FROM overtime_case WHERE student_month_id=#{id}")
    int latestRound(@Param("id") long monthId);

    @Insert("""
            INSERT INTO overtime_case(student_month_id,unit_id,round_no,status) VALUES(#{month},#{unit},#{round},'PENDING')
            """)
    void addCase(@Param("month") long month,@Param("unit") long unit,@Param("round") int round);

    @Update("""
            UPDATE overtime_case SET status='SUBMITTED',submitted_by_id=#{actor},submitted_at=#{now}
            WHERE id=#{id} AND unit_id=#{unit} AND status='PENDING'
            """)
    int submit(@Param("id") long id,@Param("unit") long unit,@Param("actor") long actor,@Param("now") LocalDateTime now);

    @Insert("""
            INSERT INTO overtime_decision(case_id,work_revision_id,decided_by_id,decided_at,actual_minutes,final_payable_minutes,
                approved_excess_minutes,policy_note) VALUES(#{id},#{revision},#{actor},#{now},#{actual},#{payable},#{extra},#{basis})
            """)
    void decide(@Param("id") long id,@Param("revision") long revision,@Param("actor") long actor,
                @Param("now") LocalDateTime now,@Param("actual") int actual,@Param("payable") int payable,
                @Param("extra") int extra,@Param("basis") String basis);

    @Select("""
            SELECT w.id AS work_hours_id,d.work_revision_id,a.shift_id,d.actual_minutes,d.final_payable_minutes,
                   d.approved_excess_minutes,d.policy_note
            FROM overtime_decision d JOIN work_hour_revision r ON r.id=d.work_revision_id
            JOIN work_hour w ON w.id=r.work_hour_id JOIN shift_assignment a ON a.id=w.assignment_id
            WHERE d.case_id=#{id} ORDER BY w.id
            """)
    List<Decision> decisions(@Param("id") long id);

    @Select("SELECT approved_excess_minutes FROM overtime_decision WHERE work_revision_id=#{id}")
    Integer approved(@Param("id") long revision);
}
