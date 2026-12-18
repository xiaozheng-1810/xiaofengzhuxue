package com.xiaofengzhuxue.ai.mapper;

import com.xiaofengzhuxue.ai.dto.AiDto.Rating;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.*;

@Mapper
public interface ChatMapper {
    record Entry(long id, long user, String question, String answer, String outcome, Integer first,
                 int elapsed, Rating rating, LocalDateTime created, String chunks) {}
    record Previous(String question, String action) {}
    record Filter(LocalDateTime from, LocalDateTime to, String outcome, Rating rating) {}

    @Insert("INSERT INTO qa_conversation(user_id) VALUES(#{user})")
    void create(long user);

    @Select("SELECT LAST_INSERT_ID()")
    long inserted();

    @Select("SELECT id FROM qa_conversation WHERE id=#{id} AND user_id=#{user} AND status='ACTIVE'")
    Long owned(long id, long user);

    @Insert("""
            INSERT INTO qa_log(conversation_id,user_id,trace_id,question_redacted,result_code)
            VALUES(#{conversation},#{user},#{trace},#{question},'RUNNING')
            """)
    void start(long conversation, long user, String trace, String question);

    @Select("""
            SELECT question_redacted, action_json FROM qa_log
            WHERE conversation_id=#{conversation} AND user_id=#{user} AND result_code='ANSWERED'
            ORDER BY id DESC LIMIT 3
            """)
    List<Previous> history(long conversation, long user);

    @Update("""
            UPDATE qa_log SET answer_redacted=#{answer},action_json=#{action},result_code=#{result},
                channel_id=#{channel},index_build_id=#{build},first_token_ms=#{first},total_ms=#{elapsed},
                evidence_status=#{evidence}
            WHERE id=#{id} AND user_id=#{user} AND result_code='RUNNING'
            """)
    int finish(long id,long user,String answer,String action,String result,Long channel,Long build,
               Integer first,int elapsed,String evidence);

    @Insert("INSERT INTO qa_log_source(qa_log_id,chunk_id,rank_no,is_cited) VALUES(#{id},#{chunk},#{rank},#{cited})")
    void source(long id, long chunk, int rank, boolean cited);

    @Select("SELECT id FROM qa_log WHERE id=#{id} AND user_id=#{user} AND result_code NOT IN ('RUNNING','INTERRUPTED') FOR UPDATE")
    Long feedbackTarget(long id, long user);

    @Insert("""
            INSERT INTO qa_feedback(qa_log_id,user_id,rating_code,feedback_note,updated_at)
            VALUES(#{id},#{user},#{rating},#{comment},#{now})
            ON DUPLICATE KEY UPDATE rating_code=#{rating},feedback_note=#{comment},updated_at=#{now}
            """)
    void rate(long id, long user, Rating rating, String comment, LocalDateTime now);

    String FILTER = """
            FROM qa_log l LEFT JOIN qa_feedback f ON f.qa_log_id=l.id AND f.user_id=l.user_id
            WHERE l.result_code != 'RUNNING'
            <if test="filter.from != null">AND l.created_at &gt;= #{filter.from}</if>
            <if test="filter.to != null">AND l.created_at &lt; #{filter.to}</if>
            <if test="filter.outcome != null">AND l.result_code=#{filter.outcome}</if>
            <if test="filter.rating != null">AND f.rating_code=#{filter.rating}</if>
            """;

    @Select("<script>SELECT COUNT(*) " + FILTER + "</script>")
    long count(@Param("filter") Filter filter);

    @Select("""
            <script>SELECT l.id,l.user_id,l.question_redacted,l.answer_redacted,l.result_code,l.first_token_ms,
                l.total_ms,f.rating_code,l.created_at,
                (SELECT GROUP_CONCAT(s.chunk_id ORDER BY s.rank_no) FROM qa_log_source s WHERE s.qa_log_id=l.id)
            """ + FILTER + " ORDER BY l.created_at DESC,l.id DESC LIMIT #{limit} OFFSET #{offset}</script>")
    List<Entry> logs(@Param("filter") Filter filter, @Param("limit") int limit, @Param("offset") long offset);
}
