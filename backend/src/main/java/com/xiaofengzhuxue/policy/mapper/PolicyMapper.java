package com.xiaofengzhuxue.policy.mapper;

import com.xiaofengzhuxue.policy.dto.PolicyDto.Status;
import com.xiaofengzhuxue.policy.dto.PolicyDto.Type;
import com.xiaofengzhuxue.policy.entity.PolicyRows.Original;
import com.xiaofengzhuxue.policy.entity.PolicyRows.TextChunk;
import com.xiaofengzhuxue.policy.entity.PolicyRows.Version;
import java.time.LocalDate;
import java.util.List;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface PolicyMapper {
    String COLUMNS = """
            SELECT v.id, d.id AS document_id, d.document_code AS policy_code, v.title_snapshot AS title,
                v.version_label, v.document_type_code AS document_type, v.effective_on, v.expires_on,
                v.file_id, v.source_url, v.status
            """;
    String FROM = " FROM kb_document_version v JOIN kb_document d ON d.id=v.document_id ";
    String VISIBLE = """
            d.status='ACTIVE' AND v.status='ACTIVE' AND v.effective_on <= #{day}
                AND (v.expires_on IS NULL OR #{day} < v.expires_on)
            """;
    String FILTER = """
            <where>
                <if test="day != null">d.status='ACTIVE' AND v.status='ACTIVE' AND v.effective_on &lt;= #{day}
                    AND (v.expires_on IS NULL OR #{day} &lt; v.expires_on)</if>
                <if test="status != null">AND v.status=#{status}</if>
                <if test="keyword != null">AND LOCATE(#{keyword}, v.title_snapshot) > 0</if>
            </where>
            """;

    @Select("<script>" + COLUMNS + FROM + FILTER
            + " ORDER BY v.effective_on DESC, v.id DESC LIMIT #{limit} OFFSET #{offset}</script>")
    List<Version> list(@Param("day") LocalDate day, @Param("status") Status status,
                       @Param("keyword") String keyword, @Param("limit") int limit, @Param("offset") long offset);

    @Select("<script>SELECT COUNT(*)" + FROM + FILTER + "</script>")
    long count(@Param("day") LocalDate day, @Param("status") Status status, @Param("keyword") String keyword);

    @Select(COLUMNS + FROM + " WHERE v.id=#{id}")
    Version version(@Param("id") long id);

    @Select(COLUMNS + FROM + " WHERE v.id=#{id} AND " + VISIBLE)
    Version visible(@Param("id") long id, @Param("day") LocalDate day);

    @Select("SELECT c.id,c.document_version_id,c.clause_no,c.content " + FROM
            + " JOIN kb_chunk c ON c.document_version_id=v.id WHERE " + VISIBLE + " ORDER BY c.id")
    List<TextChunk> corpus(@Param("day") LocalDate day);

    @Insert("""
            INSERT INTO kb_document(document_code,title) VALUES(#{code},#{title})
            ON DUPLICATE KEY UPDATE id=id
            """)
    void ensureDocument(@Param("code") String code, @Param("title") String title);

    @Select("SELECT id FROM kb_document WHERE document_code=#{code} FOR UPDATE")
    long lockByCode(@Param("code") String code);

    @Select("SELECT id FROM kb_document WHERE id=#{id} FOR UPDATE")
    long lockDocument(@Param("id") long id);

    @Select("SELECT LAST_INSERT_ID()")
    long inserted();

    @Insert("""
            INSERT INTO stored_file(storage_key,original_name,content_type,size_bytes,sha256,purpose,uploaded_by_id)
            VALUES(#{key},#{name},#{media},#{size},#{sha},'POLICY_ORIGINAL',#{actor})
            """)
    void store(@Param("key") String key, @Param("name") String name, @Param("media") String media,
               @Param("size") int size, @Param("sha") byte[] sha, @Param("actor") long actor);

    @Select("SELECT storage_key,original_name,content_type FROM stored_file WHERE id=#{id} AND purpose='POLICY_ORIGINAL'")
    Original original(@Param("id") long id);

    @Insert("""
            INSERT INTO kb_document_version(document_id,version_label,title_snapshot,document_type_code,effective_on,file_id,source_url)
            VALUES(#{document},#{version},#{title},#{type},#{effectiveOn},#{file},#{url})
            """)
    void create(@Param("document") long document, @Param("version") String version, @Param("title") String title,
                @Param("type") Type type, @Param("effectiveOn") LocalDate effectiveOn,
                @Param("file") Long file, @Param("url") String url);

    @Select(COLUMNS + FROM + " WHERE d.id=#{id} AND v.status='ACTIVE' ORDER BY v.effective_on DESC,v.id DESC LIMIT 1")
    Version latestActive(@Param("id") long id);

    @Update("UPDATE kb_document_version SET expires_on=#{end} WHERE id=#{id} AND status='ACTIVE' AND expires_on IS NULL")
    int close(@Param("id") long id, @Param("end") LocalDate end);

    @Update("""
            UPDATE kb_document_version SET effective_on=#{day}, status='ACTIVE', published_by_id=#{actor},
                published_at=UTC_TIMESTAMP(3) WHERE id=#{id} AND status='DRAFT'
            """)
    int publish(@Param("id") long id, @Param("day") LocalDate day, @Param("actor") long actor);

    @Update("UPDATE kb_document_version SET effective_on=#{day} WHERE id=#{id} AND status='DRAFT'")
    int changeDraftDate(@Param("id") long id, @Param("day") LocalDate day);

    @Update("UPDATE kb_document_version SET status='RETIRED' WHERE id=#{id} AND status<>'RETIRED'")
    int retire(@Param("id") long id);

    @Insert("""
            <script>INSERT INTO kb_chunk(document_version_id,chunk_no,clause_no,content) VALUES
            <foreach collection="items" item="item" separator=",">
                (#{version},#{item.position},#{item.clause},#{item.text})
            </foreach></script>
            """)
    void addChunks(@Param("version") long version, @Param("items") List<NewChunk> items);

    @Select("""
            SELECT id,document_version_id,clause_no,content FROM kb_chunk
            WHERE document_version_id=#{id} ORDER BY chunk_no LIMIT #{limit} OFFSET #{offset}
            """)
    List<TextChunk> chunks(@Param("id") long id, @Param("limit") int limit, @Param("offset") long offset);

    @Select("SELECT COUNT(*) FROM kb_chunk WHERE document_version_id=#{id}")
    long countChunks(@Param("id") long id);

    @Select("SELECT id,document_version_id,clause_no,content FROM kb_chunk WHERE id=#{id}")
    TextChunk chunk(@Param("id") long id);

    public record NewChunk(int position, String clause, String text) {}
}
