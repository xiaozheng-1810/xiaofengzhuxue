package com.xiaofengzhuxue.workhour.mapper;

import com.xiaofengzhuxue.common.web.BusinessTime;
import com.xiaofengzhuxue.workhour.entity.WorkRows.*;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.*;

@Mapper
public interface WorkMapper {
    @Select("""
            SELECT COALESCE(SUM(
                CASE WHEN r.status = 'LOCKED' THEN r.payable_minutes
                     ELSE GREATEST(
                         COALESCE(CASE r.status
                             WHEN 'PENDING_UNIT' THEN r.student_confirmed_minutes
                             WHEN 'PENDING_CENTER' THEN r.unit_audited_minutes
                         END, 0),
                         COALESCE((SELECT old.payable_minutes FROM work_hour_revision old
                             WHERE old.work_hour_id = w.id AND old.status = 'LOCKED'
                             ORDER BY old.revision_no DESC LIMIT 1), 0))
                END), 0)
            FROM work_hour w
            JOIN work_hour_revision r ON r.work_hour_id = w.id
                AND r.revision_no = (SELECT MAX(latest.revision_no) FROM work_hour_revision latest
                                     WHERE latest.work_hour_id = w.id)
            WHERE w.student_id = #{student} AND w.work_month = #{month}
            """)
    long confirmedMinutes(@Param("student") long student, @Param("month") LocalDate month);

    String COLUMNS = """
            SELECT w.id,r.id AS revision_id,r.revision_no,w.assignment_id,a.shift_id,w.student_id,
                   st.user_id,w.unit_id,w.work_month,r.status,s.start_at,s.end_at,r.verified_in_at,r.verified_out_at,
                   r.base_minutes,r.requested_extra_minutes,r.verified_extra_minutes,r.student_confirmed_minutes,
                   r.unit_audited_minutes,r.actual_minutes,r.payable_minutes,r.lock_type
            FROM work_hour w JOIN work_hour_revision r ON r.work_hour_id=w.id
            JOIN student st ON st.id=w.student_id JOIN shift_assignment a ON a.id=w.assignment_id
            JOIN job_shift s ON s.id=a.shift_id
            """;
    String LATEST = "r.revision_no=(SELECT MAX(x.revision_no) FROM work_hour_revision x WHERE x.work_hour_id=w.id)";
    String FILTER = """
            <if test="student != null">AND w.student_id=#{student}</if>
            <if test="unit != null">AND w.unit_id=#{unit}</if>
            <if test="shift != null">AND a.shift_id=#{shift}</if>
            <if test="month != null">AND w.work_month=#{month}</if>
            <if test="status != null">AND r.status=#{status}</if>
            """;

    @Select("<script>"+COLUMNS+" WHERE w.id=#{id} "+
            "<choose><when test='revision != null'>AND r.id=#{revision}</when><otherwise>AND "+LATEST+"</otherwise></choose>"+
            FILTER+"</script>")
    Work find(@Param("id") long id,@Param("revision") Long revision,
              @Param("student") Long student,@Param("unit") Long unit,@Param("shift") Long shift,
              @Param("month") LocalDate month,@Param("status") String status);

    @Select("<script>"+COLUMNS+" WHERE "+LATEST+FILTER+" ORDER BY w.work_month DESC,w.id DESC LIMIT #{limit} OFFSET #{offset}</script>")
    List<Work> list(@Param("student") Long student,@Param("unit") Long unit,@Param("shift") Long shift,
                    @Param("month") LocalDate month,@Param("status") String status,@Param("limit") int limit,@Param("offset") long offset);

    @Select("<script>SELECT COUNT(*) FROM ("+COLUMNS+" WHERE "+LATEST+FILTER+") work_count</script>")
    long count(@Param("student") Long student,@Param("unit") Long unit,@Param("shift") Long shift,
               @Param("month") LocalDate month,@Param("status") String status);

    @Select(COLUMNS+" WHERE w.assignment_id=#{assignment} AND w.work_month=#{month} AND "+LATEST)
    Work forAssignment(@Param("assignment") long assignment,@Param("month") LocalDate month);

    @Select(COLUMNS+" WHERE w.student_id=#{student} AND w.work_month=#{month} AND "+LATEST+" ORDER BY w.id")
    List<Work> studentMonth(@Param("student") long student,@Param("month") LocalDate month);

    @Select(COLUMNS + " WHERE w.id=#{id} AND r.status='LOCKED' ORDER BY r.revision_no DESC LIMIT 1")
    Work latestLocked(@Param("id") long workHoursId);

    @Select("""
            SELECT EXISTS (
                SELECT 1 FROM settlement_work_source source
                JOIN settlement_item item ON item.id=source.item_id
                JOIN settlement_posting posting ON posting.id=item.posting_id
                WHERE source.work_revision_id=#{id} AND posting.status<>'DRAFT'
            )
            """)
    boolean alreadyPublished(@Param("id") long revision);

    @Insert("""
            INSERT INTO work_hour_revision(work_hour_id,revision_no,status,verified_in_at,verified_out_at,
                base_minutes,requested_extra_minutes,verified_extra_minutes,student_confirmed_minutes,
                unit_audited_minutes,actual_minutes,verified_at)
            SELECT work_hour_id,revision_no+1,'OVERTIME_PENDING',verified_in_at,verified_out_at,
                base_minutes,requested_extra_minutes,verified_extra_minutes,student_confirmed_minutes,
                unit_audited_minutes,actual_minutes,verified_at
            FROM work_hour_revision WHERE id=#{id} AND status='LOCKED'
            """)
    int reopenForOvertime(@Param("id") long revision);

    @Insert("""
            INSERT INTO work_base_segment(work_revision_id,start_at,end_at,source_kind,objection_id)
            SELECT #{target},start_at,end_at,source_kind,objection_id FROM work_base_segment
            WHERE work_revision_id=#{source}
            """)
    void copyBase(@Param("source") long previousRevision,@Param("target") long newRevision);

    @Insert("""
            INSERT INTO work_extra_review(extra_request_id,work_revision_id,reviewer_user_id,review_stage,
                result_code,reviewed_at,review_note,reviewed_intervals_json)
            SELECT extra_request_id,#{target},reviewer_user_id,review_stage,result_code,reviewed_at,review_note,
                reviewed_intervals_json FROM work_extra_review WHERE work_revision_id=#{source}
            """)
    void copyExtraReviews(@Param("source") long previousRevision,@Param("target") long newRevision);

    @Select("SELECT id FROM work_hour_revision WHERE id=#{id} FOR UPDATE")
    Long lock(@Param("id") long revision);

    @Select("""
            SELECT start_at,end_at FROM work_base_segment WHERE work_revision_id=#{id} ORDER BY start_at,end_at
            """)
    List<BusinessTime.Interval> base(@Param("id") long revision);

    @Delete("DELETE FROM work_base_segment WHERE work_revision_id=#{id}")
    void clearBase(@Param("id") long revision);

    @Select("""
            SELECT DISTINCT e.id,e.start_at,e.end_at,e.request_reason AS reason
            FROM work_extra_request e JOIN work_extra_segment s ON s.extra_request_id=e.id
            WHERE s.work_revision_id=#{id} ORDER BY e.id
            """)
    List<Extra> extras(@Param("id") long revision);

    @Select("""
            SELECT result_code,reviewed_intervals_json FROM work_extra_review
            WHERE work_revision_id=#{revision} AND extra_request_id=#{extra} AND review_stage=#{stage}
            ORDER BY reviewed_at DESC,id DESC LIMIT 1
            """)
    Review extraReview(@Param("revision") long revision,@Param("extra") long extra,@Param("stage") String stage);

    @Insert("""
            INSERT INTO work_extra_request(assignment_id,submitted_by_id,start_at,end_at,request_reason)
            VALUES(#{assignment},#{actor},#{from},#{to},#{reason})
            """)
    void addExtra(@Param("assignment") long assignment,@Param("actor") long actor,@Param("from") LocalDateTime from,
                  @Param("to") LocalDateTime to,@Param("reason") String reason);

    @Insert("""
            INSERT INTO work_extra_segment(extra_request_id,work_revision_id,start_at,end_at,requested_minutes)
            VALUES(#{extra},#{revision},#{from},#{to},#{minutes})
            """)
    void addExtraSegment(@Param("extra") long extra,@Param("revision") long revision,@Param("from") LocalDateTime from,
                         @Param("to") LocalDateTime to,@Param("minutes") int minutes);

    @Update("UPDATE work_hour_revision SET requested_extra_minutes=#{minutes} WHERE id=#{id} AND status='PENDING_STUDENT'")
    int requested(@Param("id") long revision,@Param("minutes") int minutes);

    @Insert("""
            INSERT INTO work_extra_review(extra_request_id,work_revision_id,reviewer_user_id,review_stage,result_code,
                reviewed_at,review_note,reviewed_intervals_json) VALUES(#{extra},#{revision},#{actor},#{stage},#{decision},#{now},#{reason},#{data})
            """)
    void addExtraReview(@Param("extra") long extra,@Param("revision") long revision,@Param("actor") long actor,
                        @Param("stage") String stage,@Param("decision") String decision,@Param("now") LocalDateTime now,
                        @Param("reason") String reason,@Param("data") String approved);

    @Insert("""
            INSERT INTO work_review_event(work_revision_id,action_code,actor_user_id,result_code,event_at,review_note)
            VALUES(#{revision},#{action},#{actor},#{result},#{now},#{reason})
            """)
    void record(@Param("revision") long revision,@Param("action") String action,@Param("actor") long actor,
                @Param("result") String result,@Param("now") LocalDateTime now,@Param("reason") String reason);

    @Select("""
            SELECT action_code,event_at,actor_user_id,result_code,review_note FROM work_review_event
            WHERE work_revision_id=#{id} ORDER BY event_at,id
            """)
    List<History> history(@Param("id") long revision);

    @Insert("""
            INSERT INTO work_hour_objection(work_revision_id,student_id,request_reason,status,submitted_at)
            VALUES(#{revision},#{student},#{reason},'PENDING',#{now})
            """)
    void dispute(@Param("revision") long revision,@Param("student") long student,@Param("reason") String reason,
                 @Param("now") LocalDateTime now);

    @Select("""
            SELECT id,work_revision_id,request_reason AS reason,status,submitted_at,handle_note,handled_at
            FROM work_hour_objection WHERE work_revision_id=#{revision} ORDER BY id DESC LIMIT 1
            """)
    Dispute latestDispute(@Param("revision") long revision);

    @Update("""
            UPDATE work_hour_objection SET status='RESOLVED',handled_by_id=#{actor},handled_at=#{now},handle_note=#{opinion}
            WHERE id=#{id} AND work_revision_id=#{revision} AND status='PENDING'
            """)
    int resolve(@Param("id") long id,@Param("revision") long revision,@Param("actor") long actor,
                @Param("now") LocalDateTime now,@Param("opinion") String opinion);

    @Update("""
            UPDATE work_hour_revision SET status=#{next},student_confirmed_minutes=#{student},unit_audited_minutes=#{unit},
                verified_extra_minutes=#{extra},base_minutes=#{base},actual_minutes=#{actual}
            WHERE id=#{id} AND status=#{previous}
            """)
    int transition(@Param("id") long revision,@Param("previous") String previous,@Param("next") String next,
                   @Param("student") Integer studentMinutes,@Param("unit") Integer unitMinutes,
                   @Param("extra") int extra,@Param("base") int base,@Param("actual") int actual);

    @Update("""
            UPDATE work_hour_revision SET status='LOCKED',payable_minutes=#{minutes},
                lock_type=#{type},locked_by_id=#{actor},locked_at=#{now},verified_at=#{now}
            WHERE id=#{id} AND status=#{previous}
            """)
    int finalizeRevision(@Param("id") long revision,@Param("previous") String previous,@Param("minutes") int minutes,
                         @Param("type") String type,@Param("actor") long actor,@Param("now") LocalDateTime now);

    @Insert("""
            INSERT INTO work_hour_revision(work_hour_id,revision_no,status,verified_in_at,verified_out_at,
                base_minutes,requested_extra_minutes,verified_extra_minutes,actual_minutes)
            VALUES(#{id},#{revision},'PENDING_STUDENT',#{inAt},#{outAt},#{base},0,0,#{base})
            """)
    void correction(@Param("id") long id,@Param("revision") int revision,@Param("inAt") LocalDateTime inAt,
                    @Param("outAt") LocalDateTime outAt,@Param("base") int base);

    @Select("SELECT LAST_INSERT_ID()")
    long generated();

    @Insert("""
            INSERT INTO work_extra_segment(extra_request_id,work_revision_id,start_at,end_at,requested_minutes)
            SELECT extra_request_id,#{target},start_at,end_at,requested_minutes FROM work_extra_segment
            WHERE work_revision_id=#{source}
            """)
    void copyExtraSegments(@Param("source") long source,@Param("target") long target);
}
