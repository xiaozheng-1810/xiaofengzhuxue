package com.xiaofengzhuxue.workhour.mapper;

import com.xiaofengzhuxue.workhour.entity.MonthRow;
import java.time.LocalDate;
import org.apache.ibatis.annotations.*;

@Mapper
public interface StudentMonthMapper {
    @Insert("""
            INSERT INTO student_month (student_id, work_month) VALUES (#{student}, #{month})
            ON DUPLICATE KEY UPDATE id = id
            """)
    void ensure(@Param("student") long student, @Param("month") LocalDate month);

    @Select("""
            SELECT id,student_id,work_month,limit_rule_id,limit_minutes FROM student_month
            WHERE student_id=#{student} AND work_month=#{month} FOR UPDATE
            """)
    MonthRow lock(@Param("student") long student, @Param("month") LocalDate month);

    @Update("""
            UPDATE student_month SET limit_rule_id=#{rule},limit_minutes=#{minutes}
            WHERE id=#{id} AND limit_rule_id IS NULL
            """)
    int freeze(@Param("id") long id, @Param("rule") long rule, @Param("minutes") int minutes);
}
