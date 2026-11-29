package com.xiaofengzhuxue.workhour.mapper;

import java.time.LocalDate;
import java.time.LocalDateTime;
import org.apache.ibatis.annotations.*;

@Mapper
public interface InShiftWorkMapper {
    @Select("SELECT id FROM work_hour WHERE assignment_id=#{assignment} AND work_month=#{month}")
    Long existing(@Param("assignment") long assignment, @Param("month") LocalDate month);

    @Insert("INSERT INTO work_hour(assignment_id,student_id,unit_id,work_month) VALUES(#{assignment},#{student},#{unit},#{month})")
    void work(@Param("assignment") long assignment, @Param("student") long student, @Param("unit") long unit,
              @Param("month") LocalDate month);

    @Select("SELECT LAST_INSERT_ID()")
    long generated();

    @Insert("""
            INSERT INTO work_hour_revision(work_hour_id,revision_no,status,verified_in_at,verified_out_at,base_minutes,actual_minutes,verified_at)
            VALUES(#{id},1,'PENDING_STUDENT',#{inAt},#{outAt},#{minutes},#{minutes},#{now})
            """)
    void initialize(@Param("id") long id, @Param("inAt") LocalDateTime inAt, @Param("outAt") LocalDateTime outAt,
                    @Param("minutes") int minutes, @Param("now") LocalDateTime now);

    @Insert("""
            INSERT INTO work_base_segment(work_revision_id,start_at,end_at,source_kind,objection_id)
            VALUES(#{id},#{startAt},#{endAt},#{source},#{objection})
            """)
    void segment(@Param("id") long revision, @Param("startAt") LocalDateTime startAt, @Param("endAt") LocalDateTime endAt,
                 @Param("source") String source, @Param("objection") Long objection);
}
