package com.xiaofengzhuxue.audit.mapper;

import com.xiaofengzhuxue.audit.entity.OperationLog;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface OperationLogMapper {
    String FILTERS = """
            <where>
                <if test="operatorId != null">AND actor_user_id = #{operatorId}</if>
                <if test="action != null">AND action_code = #{action}</if>
                <if test="traceId != null">AND trace_id = #{traceId}</if>
                <if test="from != null">AND created_at &gt;= #{from}</if>
                <if test="to != null">AND created_at &lt; #{to}</if>
            </where>
            """;

    @Insert("""
            INSERT INTO operation_log (actor_user_id, actor_role_code, unit_id, action_code, target_type_code,
                target_id, trace_id, result_code, summary)
            VALUES (#{actorId}, #{role}, #{unitId}, #{action}, #{targetType}, #{targetId}, #{traceId}, #{result}, #{summary})
            """)
    void insert(@Param("actorId") Long actorId, @Param("role") String role, @Param("unitId") Long unitId,
                @Param("action") String action, @Param("targetType") String targetType,
                @Param("targetId") Long targetId, @Param("traceId") String traceId,
                @Param("result") String result, @Param("summary") String summary);

    @Select("<script>SELECT COUNT(*) FROM operation_log " + FILTERS + "</script>")
    long count(@Param("operatorId") Long operatorId, @Param("action") String action,
               @Param("traceId") String traceId, @Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

    @Select("""
            <script>
            SELECT id, actor_user_id, action_code, target_type_code, target_id,
                   result_code, summary, created_at, trace_id
            FROM operation_log
            """ + FILTERS + """
            ORDER BY created_at DESC, id DESC
            LIMIT #{pageSize} OFFSET #{offset}
            </script>
            """)
    List<OperationLog> search(@Param("operatorId") Long operatorId, @Param("action") String action,
                              @Param("traceId") String traceId, @Param("from") LocalDateTime from,
                              @Param("to") LocalDateTime to, @Param("pageSize") int pageSize,
                              @Param("offset") long offset);
}
