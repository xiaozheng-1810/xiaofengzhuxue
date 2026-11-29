package com.xiaofengzhuxue.notice.mapper;

import com.xiaofengzhuxue.notice.entity.NoticeRow;
import java.util.List;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface NoticeMapper {
    String COLUMNS = "SELECT id,notice_type_code AS type,title,body,target_type_code AS target_type,"
            + "target_id,created_at,read_at FROM user_notice";
    String FILTER = """
            WHERE recipient_user_id=#{user}
            <if test="unread != null">
                <choose><when test="unread">AND read_at IS NULL</when><otherwise>AND read_at IS NOT NULL</otherwise></choose>
            </if>
            <if test="type != null and type != ''">AND notice_type_code=#{type}</if>
            """;

    @Select("<script>" + COLUMNS + " " + FILTER + " ORDER BY created_at DESC,id DESC LIMIT #{limit} OFFSET #{offset}</script>")
    List<NoticeRow> list(@Param("user") long userId,@Param("unread") Boolean unread,@Param("type") String type,
                         @Param("limit") int limit,@Param("offset") long offset);

    @Select("<script>SELECT COUNT(*) FROM user_notice " + FILTER + "</script>")
    long count(@Param("user") long userId,@Param("unread") Boolean unread,@Param("type") String type);

    @Select(COLUMNS + " WHERE id=#{id} AND recipient_user_id=#{user}")
    NoticeRow find(@Param("id") long id,@Param("user") long userId);

    @Update("UPDATE user_notice SET read_at=UTC_TIMESTAMP(3) WHERE id=#{id} AND recipient_user_id=#{user} AND read_at IS NULL")
    int markRead(@Param("id") long id,@Param("user") long userId);

    @Insert("""
            INSERT INTO user_notice (recipient_user_id, event_key, notice_type_code, title, body,
                target_type_code, target_id)
            VALUES (#{userId}, #{eventKey}, #{type}, #{title}, #{body}, #{targetType}, #{targetId})
            """)
    void send(@Param("userId") long userId, @Param("eventKey") String eventKey, @Param("type") String type,
              @Param("title") String title, @Param("body") String body, @Param("targetType") String targetType,
              @Param("targetId") long targetId);
}
