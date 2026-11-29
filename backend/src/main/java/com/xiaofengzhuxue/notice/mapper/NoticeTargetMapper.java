package com.xiaofengzhuxue.notice.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface NoticeTargetMapper {
    String ASSIGNMENT_SCOPE = "AND ((#{student} IS NOT NULL AND a.student_id=#{student}) OR "
            + "(#{unit} IS NOT NULL AND p.unit_id=#{unit}))";

    @Select("""
            SELECT CONCAT('S-',v.id) AS id,NULL AS shift_id,NULL AS application_id
            FROM student_verification v JOIN student s ON s.id=v.student_id WHERE v.id=#{id} AND s.user_id=#{actor}
            """)
    Link studentQualification(@Param("id") long id,@Param("actor") long actor);

    @Select("""
            SELECT CONCAT('E-',id) AS id,NULL AS shift_id,NULL AS application_id
            FROM unit_verification WHERE id=#{id} AND unit_id=#{unit} AND submitted_by_id=#{actor}
            """)
    Link employerQualification(@Param("id") long id,@Param("unit") long unit,@Param("actor") long actor);

    @Select("SELECT CAST(id AS CHAR) AS id,NULL AS shift_id,NULL AS application_id FROM job_post WHERE id=#{id} AND unit_id=#{unit}")
    Link post(@Param("id") long id,@Param("unit") long unit);

    @Select("""
            SELECT CAST(a.id AS CHAR) AS id,CAST(a.shift_id AS CHAR) AS shift_id,CAST(a.id AS CHAR) AS application_id
            FROM shift_application a JOIN job_shift s ON s.id=a.shift_id JOIN job_post p ON p.id=s.post_id
            WHERE a.id=#{id}
            """+ASSIGNMENT_SCOPE)
    Link application(@Param("id") long id,@Param("student") Long student,@Param("unit") Long unit);

    @Select("""
            SELECT CAST(i.id AS CHAR) AS id,CAST(a.shift_id AS CHAR) AS shift_id,CAST(a.id AS CHAR) AS application_id
            FROM waitlist_invitation i JOIN shift_application a ON a.id=i.application_id
            JOIN job_shift s ON s.id=a.shift_id JOIN job_post p ON p.id=s.post_id WHERE i.id=#{id}
            """+ASSIGNMENT_SCOPE)
    Link invitation(@Param("id") long id,@Param("student") Long student,@Param("unit") Long unit);

    @Select("""
            SELECT CAST(r.id AS CHAR) AS id,CAST(a.shift_id AS CHAR) AS shift_id,CAST(a.application_id AS CHAR) AS application_id
            FROM shift_leave_request r JOIN shift_assignment a ON a.id=r.assignment_id
            JOIN job_shift s ON s.id=a.shift_id JOIN job_post p ON p.id=s.post_id WHERE r.id=#{id}
            """+ASSIGNMENT_SCOPE)
    Link leave(@Param("id") long id,@Param("student") Long student,@Param("unit") Long unit);

    @Select("""
            SELECT CAST(r.id AS CHAR) AS id,CAST(a.shift_id AS CHAR) AS shift_id,CAST(a.application_id AS CHAR) AS application_id
            FROM shift_change_request r JOIN shift_assignment a ON a.id=r.source_assignment_id
            JOIN job_shift s ON s.id=a.shift_id JOIN job_post p ON p.id=s.post_id WHERE r.id=#{id}
            """+ASSIGNMENT_SCOPE)
    Link change(@Param("id") long id,@Param("student") Long student,@Param("unit") Long unit);

    @Select("""
            SELECT CAST(a.id AS CHAR) AS id,CAST(a.shift_id AS CHAR) AS shift_id,CAST(a.application_id AS CHAR) AS application_id
            FROM attendance_case c JOIN shift_assignment a ON a.id=c.assignment_id
            JOIN job_shift s ON s.id=a.shift_id JOIN job_post p ON p.id=s.post_id WHERE a.id=#{id}
            """+ASSIGNMENT_SCOPE)
    Link attendance(@Param("id") long id,@Param("student") Long student,@Param("unit") Long unit);

    @Select("""
            SELECT CAST(w.id AS CHAR) AS id,CAST(a.shift_id AS CHAR) AS shift_id,CAST(a.application_id AS CHAR) AS application_id
            FROM work_hour w JOIN shift_assignment a ON a.id=w.assignment_id
            WHERE w.id=#{id} AND ((#{student} IS NOT NULL AND w.student_id=#{student}) OR
                (#{unit} IS NOT NULL AND w.unit_id=#{unit}))
            """)
    Link work(@Param("id") long id,@Param("student") Long student,@Param("unit") Long unit);

    @Select("""
            SELECT CAST(b.id AS CHAR) AS id,NULL AS shift_id,NULL AS application_id FROM settlement_bill b
            WHERE b.id=#{id} AND b.student_id=#{student} AND EXISTS (
                SELECT 1 FROM settlement_posting p WHERE p.bill_id=b.id AND p.status IN ('PUBLISHED','FINALIZED')
            )
            """)
    Link settlement(@Param("id") long id,@Param("student") long student);

    @Select("""
            SELECT CAST(a.id AS CHAR) AS id,NULL AS shift_id,NULL AS application_id FROM settlement_appeal a
            JOIN settlement_item i ON i.id=a.item_id WHERE a.id=#{id} AND (
                (#{student} IS NOT NULL AND a.student_id=#{student}) OR (#{unit} IS NOT NULL AND i.unit_id=#{unit})
            )
            """)
    Link appeal(@Param("id") long id,@Param("student") Long student,@Param("unit") Long unit);

    record Link(String id, String shiftId, String applicationId) {}
}
