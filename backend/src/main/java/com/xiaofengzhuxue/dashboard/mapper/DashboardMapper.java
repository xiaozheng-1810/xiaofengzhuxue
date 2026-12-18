package com.xiaofengzhuxue.dashboard.mapper;

import com.xiaofengzhuxue.recruitment.entity.RecruitmentRows.Shift;
import com.xiaofengzhuxue.recruitment.mapper.RecruitmentMapper;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface DashboardMapper {
    String TODO_FILTER = """
            WHERE p.unit_id = #{unit}
            <choose>
              <when test="todo == 'APPLICATION' or todo == 'WAITLIST'">
                AND s.status = 'SCHEDULED' AND s.start_at &gt; #{now}
                AND EXISTS (SELECT 1 FROM shift_application a WHERE a.shift_id = s.id
                    AND a.status = CASE WHEN #{todo} = 'APPLICATION' THEN 'PENDING' ELSE 'WAITLISTED' END)
              </when>
              <when test="todo == 'LEAVE_REVIEW'">
                AND EXISTS (SELECT 1 FROM shift_assignment a JOIN shift_leave_request r ON r.assignment_id = a.id
                    WHERE a.shift_id = s.id AND r.status = 'PENDING')
              </when>
              <when test="todo == 'SHIFT_CHANGE'">
                AND EXISTS (SELECT 1 FROM shift_assignment a JOIN shift_change_request r ON r.source_assignment_id = a.id
                    WHERE a.shift_id = s.id AND r.status = 'PENDING' AND r.expires_at &gt; #{now})
              </when>
              <when test="todo == 'MAKEUP_REVIEW'">
                AND EXISTS (SELECT 1 FROM shift_assignment a JOIN attendance_case c ON c.assignment_id = a.id
                    JOIN attendance_correction r ON r.attendance_id = c.id
                    WHERE a.shift_id = s.id AND r.status = 'PENDING')
              </when>
              <otherwise>AND 1 = 0</otherwise>
            </choose>
            """;

    @Select("<script>" + RecruitmentMapper.SHIFT_COLUMNS + TODO_FILTER
            + " ORDER BY s.start_at, s.id LIMIT #{limit} OFFSET #{offset}</script>")
    List<Shift> todoShifts(@Param("unit") long unit, @Param("todo") String todo, @Param("now") LocalDateTime now,
                           @Param("limit") int limit, @Param("offset") long offset);

    @Select("<script>SELECT COUNT(*) FROM job_shift s JOIN job_post p ON p.id = s.post_id " + TODO_FILTER + "</script>")
    long countTodoShifts(@Param("unit") long unit, @Param("todo") String todo, @Param("now") LocalDateTime now);

    @Select("""
            SELECT COUNT(*) FROM shift_application a
            JOIN job_shift s ON s.id = a.shift_id
            JOIN job_post p ON p.id = s.post_id
            WHERE p.unit_id = #{unit} AND a.status = #{status}
                AND s.status = 'SCHEDULED' AND s.start_at > #{now}
            """)
    long candidates(@Param("unit") long unit, @Param("status") String status, @Param("now") LocalDateTime now);
}
