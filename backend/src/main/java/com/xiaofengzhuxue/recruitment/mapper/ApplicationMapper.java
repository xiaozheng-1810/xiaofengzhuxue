package com.xiaofengzhuxue.recruitment.mapper;

import com.xiaofengzhuxue.common.web.BusinessTime;
import com.xiaofengzhuxue.recruitment.entity.ApplicationRows.*;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.*;

@Mapper
public interface ApplicationMapper {
    String APPLICATION = """
            SELECT a.id, a.shift_id, s.post_id, a.student_id, p.unit_id, st.user_id,
                   a.kind, a.status, a.apply_note, a.close_reason, a.created_at,
                   st.real_name, st.student_no, st.is_hardship AS hardship,
                   EXISTS (SELECT 1 FROM shift_assignment sa JOIN job_shift os ON os.id = sa.shift_id
                           WHERE sa.student_id = a.student_id AND sa.status = 'ACTIVE' AND sa.application_id <> a.id
                             AND os.start_at < s.end_at AND os.end_at > s.start_at) AS time_conflict
            FROM shift_application a JOIN job_shift s ON s.id = a.shift_id
            JOIN job_post p ON p.id = s.post_id JOIN student st ON st.id = a.student_id
            """;
    String CANDIDATES = """
            WHERE p.unit_id = #{unitId} AND a.shift_id = #{shiftId}
            <if test="status != null">AND a.status = #{status}</if>
            <if test="keyword != null">AND st.real_name LIKE CONCAT('%', #{keyword}, '%') ESCAPE '!'</if>
            """;
    String MY_FILTER = """
            WHERE a.student_id = #{studentId}
            <if test="from != null">AND s.end_at &gt; #{from}</if>
            <if test="to != null">AND s.start_at &lt; #{to}</if>
            <choose>
              <when test="view == 'APPLYING'">
                AND a.status IN ('PENDING','WAITLISTED') AND s.status = 'SCHEDULED' AND s.start_at &gt; #{now}
              </when>
              <when test="view == 'ASSIGNED'">
                AND sa.status = 'ACTIVE' AND s.end_at &gt; #{now}
              </when>
              <when test="view == 'ENDED'">
                AND NOT (a.status IN ('PENDING','WAITLISTED') AND s.status = 'SCHEDULED' AND s.start_at &gt; #{now})
                AND (sa.id IS NULL OR sa.status &lt;&gt; 'ACTIVE' OR s.end_at &lt;= #{now})
              </when>
            </choose>
            """;
    String ASSIGNMENT = """
            SELECT a.id, a.application_id, a.shift_id, s.post_id, a.student_id, p.unit_id, st.user_id,
                   a.terms_id, a.status, st.real_name, s.start_at, s.end_at
            FROM shift_assignment a JOIN job_shift s ON s.id = a.shift_id
            JOIN job_post p ON p.id = s.post_id JOIN student st ON st.id = a.student_id
            """;
    String INVITATION = """
            SELECT i.id, i.application_id, a.shift_id, a.student_id, p.unit_id, i.invited_by_id,
                   i.status, i.expires_at, i.responded_at
            FROM waitlist_invitation i JOIN shift_application a ON a.id = i.application_id
            JOIN job_shift s ON s.id = a.shift_id JOIN job_post p ON p.id = s.post_id
            """;
    String INVITE_FILTER = """
            WHERE 1=1
            <if test="studentId != null">AND a.student_id = #{studentId}</if>
            <if test="unitId != null">AND p.unit_id = #{unitId}</if>
            <if test="shiftId != null">AND a.shift_id = #{shiftId}</if>
            <if test="status == 'PENDING'">AND i.status = 'PENDING' AND i.expires_at &gt; #{now}</if>
            <if test="status == 'EXPIRED'">AND (i.status = 'EXPIRED' OR (i.status = 'PENDING' AND i.expires_at &lt;= #{now}))</if>
            <if test="status != null and status != 'PENDING' and status != 'EXPIRED'">AND i.status = #{status}</if>
            """;

    @Select("SELECT LAST_INSERT_ID()")
    long lastInsertId();

    @Select("""
            SELECT st.id FROM student st JOIN sys_user u ON u.id = st.user_id
            WHERE st.id = #{id} AND st.qualification_status = 'APPROVED' AND u.status = 'ACTIVE'
            FOR UPDATE OF st
            """)
    Long lockApprovedStudent(@Param("id") long id);

    @Select(APPLICATION + " WHERE a.id = #{id} AND p.unit_id = #{unitId}")
    Application employerApplication(@Param("id") long id, @Param("unitId") long unitId);

    @Select(APPLICATION + " WHERE a.id = #{id} AND a.student_id = #{studentId}")
    Application studentApplication(@Param("id") long id, @Param("studentId") long studentId);

    @Select(APPLICATION + " WHERE a.shift_id = #{shiftId} AND a.student_id = #{studentId}" +
            " AND a.status IN ('PENDING','WAITLISTED') ORDER BY a.id DESC LIMIT 1")
    Application openApplication(@Param("shiftId") long shiftId, @Param("studentId") long studentId);

    @Select(APPLICATION + " WHERE a.shift_id = #{shiftId} AND a.student_id = #{studentId} ORDER BY a.id DESC LIMIT 1")
    Application latestStudentApplication(@Param("shiftId") long shiftId, @Param("studentId") long studentId);

    @Select("<script><![CDATA[" + APPLICATION + "]]>" + CANDIDATES +
            " ORDER BY a.created_at DESC,a.id DESC LIMIT #{limit} OFFSET #{offset}</script>")
    List<Application> candidates(@Param("unitId") long unitId, @Param("shiftId") long shiftId, @Param("status") String status,
                                 @Param("keyword") String keyword, @Param("limit") int limit, @Param("offset") long offset);

    @Select("<script>SELECT COUNT(*) FROM shift_application a JOIN job_shift s ON s.id = a.shift_id " +
            "JOIN job_post p ON p.id=s.post_id JOIN student st ON st.id=a.student_id " + CANDIDATES + "</script>")
    long countCandidates(@Param("unitId") long unitId, @Param("shiftId") long shiftId,
                          @Param("status") String status, @Param("keyword") String keyword);

    @Select(APPLICATION + """
            WHERE a.shift_id = #{shiftId} AND a.status = 'PENDING' AND st.is_hardship = TRUE
              AND st.qualification_status = 'APPROVED'
              AND EXISTS (SELECT 1 FROM sys_user u WHERE u.id = st.user_id AND u.status = 'ACTIVE')
            ORDER BY a.student_id
            """)
    List<Application> hardshipCandidates(@Param("shiftId") long shiftId);

    @Select("<script><![CDATA[" + APPLICATION + "]]> LEFT JOIN shift_assignment sa ON sa.application_id = a.id " + MY_FILTER +
            " ORDER BY s.start_at,a.id DESC LIMIT #{limit} OFFSET #{offset}</script>")
    List<Application> myApplications(@Param("studentId") long studentId, @Param("view") String view,
                                     @Param("from") LocalDateTime from, @Param("to") LocalDateTime to,
                                     @Param("now") LocalDateTime now, @Param("limit") int limit, @Param("offset") long offset);

    @Select("<script>SELECT COUNT(*) FROM shift_application a JOIN job_shift s ON s.id = a.shift_id " +
            " LEFT JOIN shift_assignment sa ON sa.application_id = a.id " + MY_FILTER + "</script>")
    long countMyApplications(@Param("studentId") long studentId, @Param("view") String view,
                             @Param("from") LocalDateTime from, @Param("to") LocalDateTime to, @Param("now") LocalDateTime now);

    @Insert("""
            INSERT INTO shift_application (shift_id, student_id, kind, status, apply_note)
            VALUES (#{shiftId}, #{studentId}, #{kind}, #{status}, #{note})
            """)
    void createApplication(@Param("shiftId") long shiftId, @Param("studentId") long studentId,
                           @Param("kind") String kind, @Param("status") String status, @Param("note") String note);

    @Update("""
            UPDATE shift_application SET status = #{next}, reviewed_by_id = #{actor},
                reviewed_at = #{now}, close_reason = #{reason} WHERE id = #{id} AND status = #{previous}
            """)
    int changeApplication(@Param("id") long id, @Param("previous") String previous, @Param("next") String next,
                          @Param("actor") long actor, @Param("now") LocalDateTime now, @Param("reason") String reason);

    @Select("""
            SELECT COUNT(*) FROM shift_assignment a JOIN job_shift s ON s.id=a.shift_id
            WHERE a.student_id=#{studentId} AND a.status='ACTIVE' AND s.start_at < #{endAt} AND s.end_at > #{startAt}
                  AND (#{excluded} IS NULL OR a.id <> #{excluded})
            """)
    long conflicts(@Param("studentId") long studentId, @Param("startAt") LocalDateTime startAt,
                   @Param("endAt") LocalDateTime endAt, @Param("excluded") Long excluded);

    @Select("""
            SELECT s.start_at, s.end_at FROM shift_assignment a JOIN job_shift s ON s.id=a.shift_id
            WHERE a.student_id=#{studentId} AND a.status='ACTIVE' AND s.start_at < #{endAt} AND s.end_at > #{startAt}
            ORDER BY s.start_at, s.id
            """)
    List<BusinessTime.Interval> activeIntervals(@Param("studentId") long studentId,
                                                 @Param("startAt") LocalDateTime startAt, @Param("endAt") LocalDateTime endAt);

    @Insert("""
            INSERT INTO shift_assignment (shift_id, student_id, application_id, terms_id, status, source_kind, hired_by_id, hired_at)
            VALUES (#{shiftId}, #{studentId}, #{applicationId}, #{termsId}, 'ACTIVE', #{kind}, #{actor}, #{now})
            """)
    void assign(@Param("shiftId") long shiftId, @Param("studentId") long studentId, @Param("applicationId") long applicationId,
                @Param("termsId") long termsId, @Param("kind") String kind, @Param("actor") long actor, @Param("now") LocalDateTime now);

    @Insert("INSERT INTO attendance_case (assignment_id) VALUES (#{id})")
    void attendance(@Param("id") long assignmentId);

    @Select(ASSIGNMENT + " WHERE a.application_id = #{id}")
    Assignment assignmentForApplication(@Param("id") long applicationId);

    @Select(ASSIGNMENT + " WHERE a.id = #{id} AND a.student_id = #{studentId}")
    Assignment studentAssignment(@Param("id") long id, @Param("studentId") long studentId);

    @Select(ASSIGNMENT + " WHERE a.id = #{id} AND p.unit_id = #{unitId}")
    Assignment employerAssignment(@Param("id") long id, @Param("unitId") long unitId);

    @Select("<script>" + ASSIGNMENT + " WHERE a.shift_id=#{shiftId} AND p.unit_id=#{unitId} " +
            "<if test='status != null'>AND a.status = #{status}</if> " +
            "ORDER BY a.id LIMIT #{limit} OFFSET #{offset}</script>")
    List<Assignment> roster(@Param("unitId") long unitId, @Param("shiftId") long shiftId, @Param("status") String status,
                             @Param("limit") int limit, @Param("offset") long offset);

    @Select("<script>SELECT COUNT(*) FROM shift_assignment a JOIN job_shift s ON s.id=a.shift_id " +
            "JOIN job_post p ON p.id=s.post_id WHERE a.shift_id=#{shiftId} AND p.unit_id=#{unitId} " +
            "<if test='status != null'>AND a.status = #{status}</if></script>")
    long countRoster(@Param("unitId") long unitId, @Param("shiftId") long shiftId, @Param("status") String status);

    @Select(INVITATION + " WHERE i.id=#{id} AND a.student_id=#{studentId}")
    Invitation studentInvitation(@Param("id") long id, @Param("studentId") long studentId);

    @Select(INVITATION + " WHERE i.id=#{id} AND p.unit_id=#{unitId}")
    Invitation employerInvitation(@Param("id") long id, @Param("unitId") long unitId);

    @Select(INVITATION + " WHERE i.application_id=#{id} ORDER BY i.id DESC")
    List<Invitation> invitationsForApplication(@Param("id") long applicationId);

    @Select("<script>" + INVITATION + INVITE_FILTER + " ORDER BY i.invited_at DESC, i.id DESC LIMIT #{limit} OFFSET #{offset}</script>")
    List<Invitation> invitations(@Param("studentId") Long studentId, @Param("unitId") Long unitId,
                                 @Param("shiftId") Long shiftId, @Param("status") String status, @Param("now") LocalDateTime now,
                                 @Param("limit") int limit, @Param("offset") long offset);

    @Select("<script>SELECT COUNT(*) FROM waitlist_invitation i JOIN shift_application a ON a.id=i.application_id " +
            "JOIN job_shift s ON s.id=a.shift_id JOIN job_post p ON p.id=s.post_id " + INVITE_FILTER + "</script>")
    long countInvitations(@Param("studentId") Long studentId, @Param("unitId") Long unitId,
                          @Param("shiftId") Long shiftId, @Param("status") String status, @Param("now") LocalDateTime now);

    @Insert("""
            INSERT INTO waitlist_invitation (application_id, status, invited_by_id, invited_at, expires_at)
            VALUES (#{applicationId}, 'PENDING', #{actor}, #{now}, #{expires})
            """)
    void invite(@Param("applicationId") long applicationId, @Param("actor") long actor,
                 @Param("now") LocalDateTime now, @Param("expires") LocalDateTime expires);

    @Update("""
            UPDATE waitlist_invitation SET status=#{status}, responded_at=#{now}
            WHERE id=#{id} AND status='PENDING'
            """)
    int respond(@Param("id") long id, @Param("status") String status, @Param("now") LocalDateTime now);

    @Update("""
            UPDATE waitlist_invitation SET status='CLOSED', close_reason=#{reason}
            WHERE application_id=#{applicationId} AND status='PENDING'
            """)
    void closeInvitations(@Param("applicationId") long applicationId, @Param("reason") String reason);
}
