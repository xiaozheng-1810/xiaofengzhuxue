package com.xiaofengzhuxue.ai.mapper;

import com.xiaofengzhuxue.ai.dto.AiDto.*;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.*;

@Mapper
public interface IndexMapper {
    record Build(long id, long channelId, Channel channel, String embeddingModel, int dimension,
                 byte[] corpus, String artifact, byte[] checksum) {}
    record Task(long id, String status, LocalDateTime submitted, LocalDateTime finished, String message) {}

    @Select("SELECT enabled,primary_channel_code FROM qa_config WHERE id=1")
    Config config();

    @Update("UPDATE qa_config SET enabled=#{enabled},primary_channel_code=#{preferred},configured_by_id=#{actor} WHERE id=1")
    void configure(boolean enabled, Channel preferred, long actor);

    @Select("SELECT id FROM qa_config WHERE id=1 FOR UPDATE")
    long lock();

    @Select("SELECT COUNT(*) FROM kb_rebuild_job WHERE status IN ('QUEUED','RUNNING')")
    int running();

    @Insert("INSERT INTO kb_rebuild_job(status) VALUES ('QUEUED')")
    void enqueue();

    @Select("SELECT LAST_INSERT_ID()")
    long inserted();

    @Insert("""
            INSERT INTO kb_index_build(job_id,channel_id,generation_no,embedding_model,embedding_dimension,corpus_sha256,status)
            SELECT #{job},id,#{job},#{model},#{dimension},#{hash},'QUEUED' FROM qa_channel WHERE channel_code=#{channel}
            """)
    void createBuild(long job, Channel channel, String model, int dimension, byte[] hash);

    @Select("""
            SELECT j.id,j.status,j.submitted_at,j.finished_at,
                (SELECT MAX(b.failure_note) FROM kb_index_build b WHERE b.job_id=j.id) AS message
            FROM kb_rebuild_job j WHERE j.id=#{id}
            """)
    Task task(long id);

    @Select("""
            SELECT c.channel_code,b.status FROM kb_index_build b JOIN qa_channel c ON c.id=b.channel_id
            WHERE b.job_id=#{job} ORDER BY b.channel_id
            """)
    List<Progress> stages(long job);

    String BUILD = """
            SELECT b.id,b.channel_id,c.channel_code,b.embedding_model,b.embedding_dimension,
                   b.corpus_sha256,b.artifact_key,b.artifact_sha256
            FROM kb_index_build b JOIN qa_channel c ON b.channel_id=c.id
            """;

    @Select(BUILD + " WHERE c.channel_code=#{channel} AND b.id=c.active_index_id AND b.status='SUCCEEDED'")
    Build active(Channel channel);

    @Select(BUILD + " WHERE b.job_id=#{job} ORDER BY c.id")
    List<Build> builds(long job);

    @Update("UPDATE kb_rebuild_job SET status='RUNNING' WHERE id=#{job} AND status='QUEUED'")
    int claim(long job);

    @Update("UPDATE kb_index_build SET status='RUNNING' WHERE id=#{id} AND status='QUEUED'")
    int start(long id);

    @Update("""
            UPDATE kb_index_build SET status='SUCCEEDED',artifact_key=#{key},artifact_sha256=#{checksum},
                finished_at=UTC_TIMESTAMP(3) WHERE id=#{id} AND status='RUNNING'
            """)
    int success(long id, String key, byte[] checksum);

    @Update("""
            UPDATE qa_channel SET active_index_id=#{build.id}, embedding_model=#{build.embeddingModel},
                embedding_dimension=#{build.dimension},chat_model=#{model},enabled=#{enabled} WHERE id=#{build.channelId}
            """)
    int activate(Build build, String model, boolean enabled);

    @Update("""
            UPDATE kb_index_build SET status='FAILED',failure_note=#{message},finished_at=UTC_TIMESTAMP(3)
            WHERE job_id=#{job} AND status IN ('RUNNING','QUEUED') AND (#{id} IS NULL OR id=#{id})
            """)
    void fail(long job, Long id, String message);

    @Update("""
            UPDATE kb_rebuild_job SET status=IF(EXISTS(SELECT 1 FROM kb_index_build
                WHERE job_id=#{job} AND status<>'SUCCEEDED'),'FAILED','SUCCEEDED'),finished_at=UTC_TIMESTAMP(3)
            WHERE id=#{job}
            """)
    void finish(long job);

    @Select("SELECT id FROM kb_rebuild_job WHERE status IN ('QUEUED','RUNNING')")
    List<Long> unfinished();
}
