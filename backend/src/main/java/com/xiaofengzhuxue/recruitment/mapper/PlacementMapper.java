package com.xiaofengzhuxue.recruitment.mapper;

import com.xiaofengzhuxue.recruitment.entity.ApplicationRows.Change;
import com.xiaofengzhuxue.recruitment.entity.ApplicationRows.Leave;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.*;

@Mapper
public interface PlacementMapper {
    String LEAVE = """
            SELECT r.id, r.assignment_id, a.shift_id, p.unit_id, a.student_id, r.request_reason AS reason,
                   r.status, r.review_note, r.submitted_at, r.reviewed_at
            FROM shift_leave_request r JOIN shift_assignment a ON a.id=r.assignment_id
            JOIN job_shift s ON s.id=a.shift_id JOIN job_post p ON p.id=s.post_id
            """;
    String LEAVE_FILTER = """
            WHERE p.unit_id=#{unitId}
            <if test="shiftId != null">AND a.shift_id=#{shiftId}</if>
            <if test="status != null">AND r.status=#{status}</if>
            """;
    String CHANGE = """
            SELECT r.id, r.source_assignment_id, r.target_shift_id, r.target_assignment_id, p.unit_id,
                   a.student_id, r.requested_by_id, r.request_reason AS reason, r.status, r.created_at,
                   r.expires_at, r.responded_at
            FROM shift_change_request r JOIN shift_assignment a ON a.id=r.source_assignment_id
            JOIN job_shift s ON s.id=a.shift_id JOIN job_post p ON p.id=s.post_id
            """;
    String CHANGE_FILTER = """
            WHERE 1=1
            <if test="studentId != null">AND a.student_id=#{studentId}</if>
            <if test="unitId != null">AND p.unit_id=#{unitId}</if>
            <if test="shiftId != null">AND (a.shift_id=#{shiftId} OR r.target_shift_id=#{shiftId})</if>
            <if test="status == 'PENDING'">AND r.status='PENDING' AND r.expires_at &gt; #{now}</if>
            <if test="status == 'EXPIRED'">AND (r.status='EXPIRED' OR (r.status='PENDING' AND r.expires_at &lt;= #{now}))</if>
            <if test="status != null and status != 'PENDING' and status != 'EXPIRED'">AND r.status=#{status}</if>
            """;

    @Select("SELECT id FROM student WHERE id=#{id} FOR UPDATE")
    Long lockStudent(@Param("id") long id);

    @Select(LEAVE + " WHERE r.id=#{id} AND p.unit_id=#{unitId}")
    Leave employerLeave(@Param("id") long id, @Param("unitId") long unitId);

    @Select(LEAVE + " WHERE r.id=#{id} AND a.student_id=#{studentId}")
    Leave studentLeave(@Param("id") long id, @Param("studentId") long studentId);

    @Select(LEAVE + " WHERE r.assignment_id=#{id} ORDER BY r.id DESC")
    List<Leave> assignmentLeaves(@Param("id") long assignmentId);

    @Select("<script>"+ LEAVE + LEAVE_FILTER + " ORDER BY r.submitted_at DESC,r.id DESC LIMIT #{limit} OFFSET #{offset}</script>")
    List<Leave> employerLeaves(@Param("unitId") long unitId, @Param("shiftId") Long shiftId, @Param("status") String status,
                               @Param("limit") int limit, @Param("offset") long offset);

    @Select("<script>SELECT COUNT(*) FROM (" + LEAVE + LEAVE_FILTER + ") candidate</script>")
    long countLeaves(@Param("unitId") long unitId, @Param("shiftId") Long shiftId, @Param("status") String status);

    @Insert("""
            INSERT INTO shift_leave_request (assignment_id, request_reason, status, submitted_at)
            VALUES (#{id}, #{reason}, 'PENDING', #{now})
            """)
    void createLeave(@Param("id") long assignmentId, @Param("reason") String reason, @Param("now") LocalDateTime now);

    @Update("""
            UPDATE shift_leave_request SET status=#{next}, reviewed_by_id=#{actor}, reviewed_at=#{now}, review_note=#{reason}
            WHERE id=#{id} AND status='PENDING'
            """)
    int decideLeave(@Param("id") long id, @Param("next") String next, @Param("actor") long actor,
                    @Param("now") LocalDateTime now, @Param("reason") String reason);

    @Select(CHANGE+" WHERE r.id=#{id} AND p.unit_id=#{unitId}")
    Change employerChange(@Param("id") long id, @Param("unitId") long unitId);

    @Select(CHANGE+" WHERE r.id=#{id} AND a.student_id=#{studentId}")
    Change studentChange(@Param("id") long id, @Param("studentId") long studentId);

    @Select(CHANGE+" WHERE r.source_assignment_id=#{id} OR r.target_assignment_id=#{id} ORDER BY r.id DESC")
    List<Change> assignmentChanges(@Param("id") long assignmentId);

    @Select("<script>" + CHANGE + CHANGE_FILTER + " ORDER BY r.created_at DESC,r.id DESC LIMIT #{limit} OFFSET #{offset}</script>")
    List<Change> changes(@Param("studentId") Long studentId, @Param("unitId") Long unitId, @Param("shiftId") Long shiftId,
                         @Param("status") String status, @Param("now") LocalDateTime now,
                         @Param("limit") int limit, @Param("offset") long offset);

    @Select("<script>SELECT COUNT(*) FROM (" + CHANGE + CHANGE_FILTER + ") candidates</script>")
    long countChanges(@Param("studentId") Long studentId, @Param("unitId") Long unitId, @Param("shiftId") Long shiftId,
                      @Param("status") String status, @Param("now") LocalDateTime now);

    @Insert("""
            INSERT INTO shift_change_request (source_assignment_id,target_shift_id,requested_by_id,request_reason,
                status,expires_at) VALUES (#{id},#{target},#{actor},#{reason},'PENDING',#{expires})
            """)
    void createChange(@Param("id") long assignmentId, @Param("target") long shiftId, @Param("actor") long actor,
                      @Param("reason") String reason, @Param("expires") LocalDateTime expires);

    @Update("""
            UPDATE shift_change_request SET status=#{status}, responded_at=#{now}, target_assignment_id=#{target}
            WHERE id=#{id} AND status='PENDING'
            """)
    int respond(@Param("id") long id, @Param("status") String status, @Param("now") LocalDateTime now,
                @Param("target") Long assignmentId);

    @Update("""
            UPDATE shift_change_request SET status='CLOSED', response_note=#{reason}
            WHERE source_assignment_id=#{id} AND status='PENDING'
            """)
    void closeChanges(@Param("id") long assignmentId, @Param("reason") String reason);

    @Update("""
            UPDATE shift_leave_request SET status='CLOSED', review_note=#{reason}
            WHERE assignment_id=#{id} AND status='PENDING'
            """)
    void closeLeaves(@Param("id") long assignmentId, @Param("reason") String reason);

    @Select("""
            SELECT COUNT(*) FROM attendance_punch p JOIN attendance_case c ON c.id=p.attendance_id
            WHERE c.assignment_id=#{id}
            """)
    int punches(@Param("id") long assignmentId);

    @Update("""
            UPDATE shift_assignment SET status=#{status}, released_at=#{now}, release_reason=#{reason}
            WHERE id=#{id} AND status='ACTIVE'
            """)
    int release(@Param("id") long assignmentId, @Param("status") String status,
                @Param("now") LocalDateTime now, @Param("reason") String reason);

    @Update("UPDATE attendance_case SET status='VOID' WHERE assignment_id=#{id}")
    void voidAttendance(@Param("id") long assignmentId);

    @Select("""
            SELECT a.student_id FROM shift_assignment a JOIN job_shift s ON s.id=a.shift_id
            JOIN job_post p ON p.id=s.post_id WHERE a.shift_id=#{id} AND p.unit_id=#{unitId} AND a.status='ACTIVE'
            ORDER BY a.student_id
            """)
    List<Long> assignedStudents(@Param("id") long shiftId, @Param("unitId") long unitId);

    @Select("""
            SELECT c.id FROM attendance_punch t JOIN attendance_case c ON c.id=t.attendance_id
            JOIN shift_assignment a ON a.id=c.assignment_id WHERE a.shift_id=#{id} LIMIT 1
            """)
    Long anyPunch(@Param("id") long shiftId);

    @Update("""
            UPDATE job_shift SET status='CANCELLED', cancelled_by_id=#{actor}, cancelled_at=#{now}, cancel_reason=#{reason}
            WHERE id=#{id} AND post_id=#{postId} AND status='SCHEDULED'
            """)
    int cancelShift(@Param("id") long shiftId, @Param("postId") long postId, @Param("actor") long actor,
                    @Param("now") LocalDateTime now, @Param("reason") String reason);

    @Update("""
            UPDATE waitlist_invitation i JOIN shift_application a ON a.id=i.application_id
            SET i.status='CLOSED',i.close_reason=#{reason} WHERE a.shift_id=#{id} AND i.status='PENDING'
            """)
    void closeShiftInvitations(@Param("id") long shiftId, @Param("reason") String reason);

    @Update("""
            UPDATE shift_application SET status='CLOSED',close_reason=#{reason}
            WHERE shift_id=#{id} AND status IN ('PENDING','WAITLISTED')
            """)
    void closeShiftApplications(@Param("id") long shiftId, @Param("reason") String reason);

    @Update("""
            UPDATE shift_change_request r JOIN shift_assignment a ON a.id=r.source_assignment_id SET
            r.status='CLOSED',r.response_note=#{reason}
            WHERE (a.shift_id=#{id} OR r.target_shift_id=#{id}) AND r.status='PENDING'
            """)
    void closeShiftChanges(@Param("id") long shiftId, @Param("reason") String reason);
}
