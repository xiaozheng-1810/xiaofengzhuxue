package com.xiaofengzhuxue.attendance.mapper;

import com.xiaofengzhuxue.attendance.entity.AttendanceRows.Case;
import com.xiaofengzhuxue.attendance.entity.AttendanceRows.Makeup;
import com.xiaofengzhuxue.attendance.entity.AttendanceRows.Punch;
import com.xiaofengzhuxue.attendance.entity.AttendanceRows.Replay;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.*;

@Mapper
public interface AttendanceMapper {
    String CASES = """
            SELECT c.id,c.assignment_id,a.shift_id,a.student_id,st.user_id,p.unit_id,p.id AS post_id,
                   v.location_id,v.name AS location_name,p.title AS post_title,st.real_name,
                   s.start_at,s.end_at,a.status AS assignment_status,c.status,
                   pin.punched_at AS check_in_at,pout.punched_at AS check_out_at,c.verified_in_at,c.verified_out_at,
                   c.is_late AS late,c.is_early_leave AS early_leave,c.is_missing_in AS missing_in,c.is_missing_out AS missing_out,
                   pin.location_status AS check_in_location_status,pout.location_status AS check_out_location_status,
                   lr.reviewed_at AS location_reviewed_at,lr.opinion AS location_review_opinion
            FROM attendance_case c JOIN shift_assignment a ON a.id=c.assignment_id
            JOIN student st ON st.id=a.student_id JOIN job_shift s ON s.id=a.shift_id
            JOIN job_post p ON p.id=s.post_id JOIN job_terms t ON t.id=a.terms_id
            JOIN work_location_version v ON v.id=t.location_version_id
            LEFT JOIN attendance_punch pin ON pin.attendance_id=c.id AND pin.action='CHECK_IN'
            LEFT JOIN attendance_punch pout ON pout.attendance_id=c.id AND pout.action='CHECK_OUT'
            LEFT JOIN attendance_location_review lr ON lr.attendance_id=c.id
            """;
    String CASE_FILTER = """
            WHERE 1=1
            <if test="student != null">AND a.student_id=#{student}</if>
            <if test="unit != null">AND p.unit_id=#{unit}</if>
            <if test="shift != null">AND a.shift_id=#{shift}</if>
            <if test="from != null">AND s.end_at &gt; #{from}</if>
            <if test="to != null">AND s.start_at &lt; #{to}</if>
            <if test="status != null">AND c.status=#{status}</if>
            <if test="flag == 'LATE'">AND c.is_late=TRUE</if>
            <if test="flag == 'EARLY_LEAVE'">AND c.is_early_leave=TRUE</if>
            <if test="flag == 'MISSING_IN'">AND c.is_missing_in=TRUE</if>
            <if test="flag == 'MISSING_OUT'">AND c.is_missing_out=TRUE</if>
            <if test="flag == 'LOCATION_ABNORMAL'">AND ((pin.location_status IS NOT NULL AND pin.location_status &lt;&gt; 'LOCATED') OR (pout.location_status IS NOT NULL AND pout.location_status &lt;&gt; 'LOCATED'))</if>
            """;
    String MAKEUP = """
            SELECT r.id,r.attendance_id,c.assignment_id,a.student_id,p.unit_id,r.action,r.occurred_at,
                   r.request_reason AS reason,r.status,r.submitted_at,r.review_note,r.reviewed_at
            FROM attendance_correction r JOIN attendance_case c ON c.id=r.attendance_id
            JOIN shift_assignment a ON a.id=c.assignment_id JOIN job_shift s ON s.id=a.shift_id
            JOIN job_post p ON p.id=s.post_id
            """;
    String MAKEUP_FILTER = """
            WHERE p.unit_id=#{unit}
            <if test="shift != null">AND a.shift_id=#{shift}</if>
            <if test="status != null">AND r.status=#{status}</if>
            """;

    @Select("SELECT LAST_INSERT_ID()")
    long lastInsertId();

    @Select(CASES+" WHERE a.id=#{id} AND a.student_id=#{student}")
    Case studentCase(@Param("id") long assignmentId, @Param("student") long studentId);

    @Select(CASES+" WHERE a.id=#{id} AND p.unit_id=#{unit}")
    Case employerCase(@Param("id") long assignmentId, @Param("unit") long unitId);

    @Select(CASES+"""
            WHERE a.student_id=#{student} AND v.location_id=#{location} AND a.status='ACTIVE'
              AND s.status='SCHEDULED' AND s.start_at <= TIMESTAMPADD(MINUTE,30,#{now})
              AND s.end_at >= TIMESTAMPADD(MINUTE,-60,#{now})
            ORDER BY s.start_at,a.id
            """)
    List<Case> possible(@Param("student") long studentId, @Param("location") long locationId, @Param("now") LocalDateTime now);

    @Select(CASES+"""
            WHERE a.status='ACTIVE' AND c.status IN ('PENDING','PARTIAL')
                AND s.end_at < TIMESTAMPADD(MINUTE,-60,#{now})
            ORDER BY s.end_at,c.id LIMIT 100
            """)
    List<Case> missingDue(@Param("now") LocalDateTime now);

    @Select("SELECT id FROM attendance_case WHERE assignment_id=#{id} FOR UPDATE")
    Long lock(@Param("id") long assignmentId);

    @Select("<script>"+CASES+CASE_FILTER+" ORDER BY s.start_at DESC,c.id DESC LIMIT #{limit} OFFSET #{offset}</script>")
    List<Case> list(@Param("student") Long student, @Param("unit") Long unit, @Param("shift") Long shift,
                    @Param("from") LocalDateTime from, @Param("to") LocalDateTime to, @Param("status") String status,
                    @Param("flag") String flag, @Param("limit") int limit, @Param("offset") long offset);

    @Select("<script>SELECT COUNT(*) FROM ("+CASES+CASE_FILTER+") selected_cases</script>")
    long count(@Param("student") Long student, @Param("unit") Long unit, @Param("shift") Long shift,
               @Param("from") LocalDateTime from, @Param("to") LocalDateTime to, @Param("status") String status,
               @Param("flag") String flag);

    @Select("""
            SELECT r.request_sha256,c.assignment_id,t.action,t.punched_at FROM attendance_request r
            JOIN attendance_punch t ON t.id=r.punch_id JOIN attendance_case c ON c.id=t.attendance_id
            WHERE r.student_id=#{student} AND r.request_uuid=#{uuid}
            """)
    Replay replay(@Param("student") long student, @Param("uuid") byte[] uuid);

    @Select("""
            SELECT p.id,p.attendance_id,c.assignment_id,p.action,p.punched_at FROM attendance_punch p
            JOIN attendance_case c ON c.id=p.attendance_id WHERE p.attendance_id=#{id} AND p.action=#{action}
            """)
    Punch punch(@Param("id") long attendanceId, @Param("action") String action);

    @Insert("""
            INSERT INTO attendance_punch(attendance_id,location_id,location_status,action,punched_at)
            VALUES(#{id},#{location},#{locationStatus},#{action},#{now})
            """)
    void addPunch(@Param("id") long attendanceId, @Param("location") Long location,
                  @Param("locationStatus") String locationStatus,
                  @Param("action") String action, @Param("now") LocalDateTime occurred);

    @Insert("""
            INSERT INTO attendance_request(student_id,request_uuid,request_sha256,punch_id)
            VALUES(#{student},#{uuid},#{digest},#{punch})
            """)
    void addRequest(@Param("student") long student,@Param("uuid") byte[] uuid,
                    @Param("digest") byte[] digest,@Param("punch") long punch);

    @Update("""
            UPDATE attendance_case SET status=#{status},verified_in_at=#{inAt},verified_out_at=#{outAt},
                is_late=#{late},is_early_leave=#{early},is_missing_in=#{missingIn},is_missing_out=#{missingOut}
            WHERE id=#{id}
            """)
    void update(@Param("id") long attendanceId,@Param("status") String status,@Param("inAt") LocalDateTime inAt,
                @Param("outAt") LocalDateTime outAt,@Param("late") boolean late,@Param("early") boolean early,
                @Param("missingIn") boolean missingIn,@Param("missingOut") boolean missingOut);

    @Update("""
            UPDATE attendance_case SET status='NO_SHOW',resolved_by_id=#{actor},resolved_at=#{now},resolution_reason=#{reason}
            WHERE id=#{id}
            """)
    void noShow(@Param("id") long attendanceId,@Param("actor") long actor,@Param("now") LocalDateTime now,@Param("reason") String reason);

    @Insert("""
            INSERT INTO attendance_correction(attendance_id,submitted_by_id,action,occurred_at,request_reason,status,submitted_at)
            VALUES(#{id},#{actor},#{action},#{occurred},#{reason},'PENDING',#{now})
            """)
    void makeup(@Param("id") long attendanceId,@Param("actor") long actor,@Param("action") String action,
                @Param("occurred") LocalDateTime occurred,@Param("reason") String reason,@Param("now") LocalDateTime now);

    @Select(MAKEUP+" WHERE r.attendance_id=#{id} ORDER BY r.submitted_at DESC,r.id DESC")
    List<Makeup> caseMakeups(@Param("id") long attendanceId);

    @Select(MAKEUP+" WHERE r.id=#{id} AND p.unit_id=#{unit}")
    Makeup employerMakeup(@Param("id") long id,@Param("unit") long unit);

    @Select(MAKEUP+" WHERE r.id=#{id} AND a.student_id=#{student}")
    Makeup studentMakeup(@Param("id") long id,@Param("student") long student);

    @Select("<script>"+MAKEUP+MAKEUP_FILTER+" ORDER BY r.submitted_at DESC,r.id DESC LIMIT #{limit} OFFSET #{offset}</script>")
    List<Makeup> makeups(@Param("unit") long unit,@Param("shift") Long shift,@Param("status") String status,
                         @Param("limit") int limit,@Param("offset") long offset);

    @Select("<script>SELECT COUNT(*) FROM ("+MAKEUP+MAKEUP_FILTER+") selected_requests</script>")
    long countMakeups(@Param("unit") long unit,@Param("shift") Long shift,@Param("status") String status);

    @Update("""
            UPDATE attendance_correction SET status=#{next},reviewed_by_id=#{actor},reviewed_at=#{now},review_note=#{reason}
            WHERE id=#{id} AND status='PENDING'
            """)
    int review(@Param("id") long id, @Param("next") String status,@Param("actor") long actor,
               @Param("now") LocalDateTime now,@Param("reason") String reason);

    @Insert("""
            INSERT INTO attendance_location_review(attendance_id,reviewed_by_id,reviewed_at,opinion)
            VALUES(#{id},#{actor},#{now},#{opinion})
            """)
    int addLocationReview(@Param("id") long attendanceId, @Param("actor") long actor,
                          @Param("now") LocalDateTime now, @Param("opinion") String opinion);
}
