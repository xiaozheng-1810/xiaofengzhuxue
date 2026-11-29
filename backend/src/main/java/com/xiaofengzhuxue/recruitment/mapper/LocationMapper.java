package com.xiaofengzhuxue.recruitment.mapper;

import com.xiaofengzhuxue.recruitment.entity.LocationRow;
import java.util.List;
import org.apache.ibatis.annotations.*;

@Mapper
public interface LocationMapper {
    String COLUMNS = """
            SELECT l.id, l.location_code, l.status, l.public_token, v.id AS version_id, v.revision_no, v.name, v.address
            FROM work_location l JOIN work_location_version v ON v.location_id = l.id
            """;
    String CURRENT = "v.revision_no = (SELECT MAX(x.revision_no) FROM work_location_version x WHERE x.location_id = l.id)";
    String FILTERS = """
            <if test="active != null">AND l.status = CASE WHEN #{active} THEN 'ACTIVE' ELSE 'DISABLED' END</if>
            <if test="query != null">
                AND (v.name LIKE CONCAT('%', #{query}, '%') ESCAPE '!'
                  OR l.location_code LIKE CONCAT('%', #{query}, '%') ESCAPE '!')
            </if>
            """;

    @Select(COLUMNS + " WHERE l.id = #{id} AND " + CURRENT)
    LocationRow find(@Param("id") long id);

    @Select(COLUMNS + " WHERE v.id = #{id}")
    LocationRow version(@Param("id") long id);

    @Select("SELECT id FROM work_location WHERE id = #{id} FOR UPDATE")
    Long lock(@Param("id") long id);

    @Select("<script>" + COLUMNS + " WHERE " + CURRENT + FILTERS +
            " ORDER BY l.updated_at DESC, l.id DESC LIMIT #{limit} OFFSET #{offset}</script>")
    List<LocationRow> list(@Param("active") Boolean active, @Param("query") String query,
                           @Param("limit") int limit, @Param("offset") long offset);

    @Select("<script>SELECT COUNT(*) FROM (" + COLUMNS + " WHERE " + CURRENT + FILTERS + ") rows_for_count</script>")
    long count(@Param("active") Boolean active, @Param("query") String query);

    @Select(COLUMNS + " WHERE l.public_token = #{token} AND l.status = 'ACTIVE' AND " + CURRENT)
    LocationRow activeToken(@Param("token") byte[] token);

    @Insert("INSERT INTO work_location (location_code, public_token) VALUES (#{code}, #{token})")
    void create(@Param("code") String code, @Param("token") byte[] token);

    @Select("SELECT LAST_INSERT_ID()")
    long lastInsertId();

    @Insert("""
            INSERT INTO work_location_version (location_id, revision_no, name, address)
            VALUES (#{id}, #{revision}, #{name}, #{address})
            """)
    void appendVersion(@Param("id") long id, @Param("revision") int revision,
                       @Param("name") String name, @Param("address") String address);

    @Update("UPDATE work_location SET status = #{status}, updated_at = UTC_TIMESTAMP(3) WHERE id = #{id}")
    int status(@Param("id") long id, @Param("status") String status);
}
