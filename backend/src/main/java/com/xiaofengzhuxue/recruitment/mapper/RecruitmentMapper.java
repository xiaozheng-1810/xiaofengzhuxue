package com.xiaofengzhuxue.recruitment.mapper;

import com.xiaofengzhuxue.recruitment.dto.LocationDto;
import com.xiaofengzhuxue.recruitment.entity.RecruitmentRows.Post;
import com.xiaofengzhuxue.recruitment.entity.RecruitmentRows.Shift;
import com.xiaofengzhuxue.recruitment.entity.RecruitmentRows.Terms;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.*;

@Mapper
public interface RecruitmentMapper {
    record PublicPostRow(long id, String postNo, String title, long categoryId, String description,
                         String requirements, String status, String unitName, long locationId, String name,
                         String address, BigDecimal hourlyRate, BigDecimal subsidyAmount, String subsidyRule,
                         Integer subsidyMinMinutes, boolean hardshipPriority) {}

    String PUBLIC_POST_FROM = """
            FROM job_post p JOIN employer_unit u ON u.id = p.unit_id
            JOIN job_terms t ON t.id = p.active_terms_id AND t.post_id = p.id
            JOIN work_location_version v ON v.id = t.location_version_id
            """;
    String PUBLIC_POST_COLUMNS = """
            SELECT p.id, p.post_no, p.title, p.category_id, p.description, p.requirements, p.status, u.name AS unit_name,
                   v.location_id, v.name, v.address, t.hourly_rate, t.subsidy_amount, t.subsidy_rule,
                   t.subsidy_min_minutes, t.is_hardship_priority AS hardship_priority
            """ + PUBLIC_POST_FROM;
    String POST_COLUMNS = """
            SELECT p.id, p.unit_id, p.post_no, p.title, p.category_id, p.description, p.requirements, p.status,
                   p.active_terms_id, u.name AS unit_name
            FROM job_post p JOIN employer_unit u ON u.id = p.unit_id
            """;
    String TERMS_COLUMNS = """
            SELECT t.id, t.post_id, t.revision_no, t.review_type, t.location_version_id, l.location_id,
                   t.wage_rate_id, t.hourly_rate, t.subsidy_amount, t.subsidy_rule, t.subsidy_min_minutes,
                   t.is_hardship_priority AS hardship_priority, t.status, t.proposal_snapshot_json,
                   t.submitted_at, t.reviewed_at, t.review_note
            FROM job_terms t JOIN work_location_version l ON l.id = t.location_version_id
            """;
    String SHIFT_COLUMNS = """
            SELECT s.id, s.post_id, p.unit_id, s.start_at, s.end_at, s.apply_deadline_at, s.capacity,
                   (SELECT COUNT(*) FROM shift_assignment a WHERE a.shift_id = s.id AND a.status = 'ACTIVE') AS occupied,
                   s.status, s.cancel_reason
            FROM job_shift s JOIN job_post p ON p.id = s.post_id
            """;
    String EMPLOYER_POST_FILTER = """
            WHERE p.unit_id = #{unitId}
              <if test="status != null">AND p.status = #{status}</if>
              <if test="keyword != null">
                AND (p.title LIKE CONCAT('%', #{keyword}, '%') ESCAPE '!'
                  OR p.post_no LIKE CONCAT('%', #{keyword}, '%') ESCAPE '!')
              </if>
            """;
    String PUBLIC_SHIFT_CONDITION = """
            s.post_id = p.id AND s.status = 'SCHEDULED' AND s.apply_deadline_at &gt; #{now}
            <if test="from != null">AND s.end_at &gt; #{from}</if>
            <if test="to != null">AND s.start_at &lt; #{to}</if>
            """;
    String PUBLIC_POST_FILTER = """
            WHERE p.status = 'PUBLISHED'
              <if test="postNo != null">AND p.post_no = #{postNo}</if>
              <if test="keyword != null">
                AND (p.title LIKE CONCAT('%', #{keyword}, '%') ESCAPE '!'
                  OR p.description LIKE CONCAT('%', #{keyword}, '%') ESCAPE '!')
              </if>
              <if test="categoryId != null">AND p.category_id = #{categoryId}</if>
              <if test="locationId != null">AND v.location_id = #{locationId}</if>
              AND EXISTS (SELECT 1 FROM job_shift s WHERE
            """ + PUBLIC_SHIFT_CONDITION + ")";
    String SHIFT_FILTER = """
            <if test="unitId != null">AND p.unit_id = #{unitId}</if>
            <if test="postId != null">AND s.post_id = #{postId}</if>
            <if test="from != null">AND s.end_at &gt; #{from}</if>
            <if test="to != null">AND s.start_at &lt; #{to}</if>
            <if test="status == 'CANCELLED'">AND s.status = 'CANCELLED'</if>
            <if test="status == 'OPEN'">AND s.status = 'SCHEDULED' AND s.end_at &gt; #{now}</if>
            <if test="status == 'ENDED'">AND s.status = 'SCHEDULED' AND s.end_at &lt;= #{now}</if>
            """;

    @Select("SELECT LAST_INSERT_ID()")
    long lastInsertId();

    @Select("SELECT id FROM employer_unit WHERE id = #{id} AND qualification_status = 'APPROVED' FOR UPDATE")
    Long lockApprovedUnit(@Param("id") long id);

    @Select("SELECT id FROM job_post WHERE id = #{postId} AND unit_id = #{unitId} FOR UPDATE")
    Long lockPost(@Param("postId") long postId, @Param("unitId") long unitId);

    @Select("SELECT id FROM job_shift WHERE id = #{shiftId} AND post_id = #{postId} FOR UPDATE")
    Long lockShift(@Param("postId") long postId, @Param("shiftId") long shiftId);

    @Select(POST_COLUMNS + " WHERE p.id = #{id} AND p.unit_id = #{unitId}")
    Post employerPost(@Param("id") long id, @Param("unitId") long unitId);

    @Select(PUBLIC_POST_COLUMNS + " WHERE p.id = #{id} AND p.status = 'PUBLISHED'")
    PublicPostRow publicPost(@Param("id") long id);

    @Select("""
            SELECT CAST(v.location_id AS CHAR) AS location_id,v.name,v.address
            FROM work_location_version v
            WHERE v.id IN (SELECT MAX(t.location_version_id) FROM job_post p
                JOIN job_terms t ON t.id=p.active_terms_id
                JOIN work_location_version selected ON selected.id=t.location_version_id
                JOIN job_shift s ON s.post_id=p.id AND s.status='SCHEDULED' AND s.apply_deadline_at>#{now}
                WHERE p.status='PUBLISHED' GROUP BY selected.location_id)
            ORDER BY v.name,v.location_id
            """)
    List<LocationDto.Location> publicLocations(@Param("now") LocalDateTime now);

    @Select("<script>" + POST_COLUMNS + EMPLOYER_POST_FILTER +
            " ORDER BY p.updated_at DESC, p.id DESC LIMIT #{limit} OFFSET #{offset}</script>")
    List<Post> employerPosts(@Param("unitId") long unitId, @Param("status") String status, @Param("keyword") String keyword,
                             @Param("limit") int limit, @Param("offset") long offset);

    @Select("<script>SELECT COUNT(*) FROM job_post p " + EMPLOYER_POST_FILTER + "</script>")
    long countEmployerPosts(@Param("unitId") long unitId, @Param("status") String status, @Param("keyword") String keyword);

    @Select("<script>" + PUBLIC_POST_COLUMNS + PUBLIC_POST_FILTER +
            " ORDER BY (SELECT MIN(s.start_at) FROM job_shift s WHERE " + PUBLIC_SHIFT_CONDITION +
            "), p.id LIMIT #{limit} OFFSET #{offset}</script>")
    List<PublicPostRow> publicPosts(@Param("keyword") String keyword, @Param("postNo") String postNo,
                           @Param("categoryId") Long categoryId, @Param("locationId") Long locationId,
                           @Param("from") LocalDateTime from, @Param("to") LocalDateTime to,
                           @Param("now") LocalDateTime now, @Param("limit") int limit, @Param("offset") long offset);

    @Select("<script>SELECT COUNT(*) " + PUBLIC_POST_FROM + PUBLIC_POST_FILTER + "</script>")
    long countPublicPosts(@Param("keyword") String keyword, @Param("postNo") String postNo,
                          @Param("categoryId") Long categoryId, @Param("locationId") Long locationId,
                          @Param("from") LocalDateTime from, @Param("to") LocalDateTime to, @Param("now") LocalDateTime now);

    @Select(TERMS_COLUMNS + " WHERE t.post_id = #{id} ORDER BY t.revision_no DESC LIMIT 1")
    Terms latestTerms(@Param("id") long postId);

    @Select(TERMS_COLUMNS + " WHERE t.id = #{id}")
    Terms terms(@Param("id") long id);

    @Select("""
            SELECT id FROM sys_dict_item
            WHERE id = #{id} AND dict_code = 'POST_CATEGORY' AND status = 'ACTIVE' FOR SHARE
            """)
    Long activeCategory(@Param("id") long id);

    @Select("""
            SELECT w.id FROM wage_rate w WHERE w.status = 'ACTIVE' AND w.hourly_rate = #{rate}
              AND w.revision_no = (SELECT MAX(x.revision_no) FROM wage_rate x WHERE x.rate_code = w.rate_code)
            ORDER BY w.id LIMIT 1
            """)
    Long currentRate(@Param("rate") BigDecimal rate);

    @Insert("""
            INSERT INTO job_post (unit_id, post_no, title, category_id, description, requirements, status)
            VALUES (#{unitId}, #{postNo}, #{title}, #{categoryId}, #{description}, #{eligibility}, 'DRAFT')
            """)
    void createPost(@Param("unitId") long unitId, @Param("postNo") String postNo, @Param("title") String title,
                    @Param("categoryId") long categoryId, @Param("description") String description,
                    @Param("eligibility") String eligibility);

    @Update("""
            UPDATE job_post SET title = #{title}, category_id = #{categoryId}, description = #{description},
                requirements = #{eligibility}, row_version = row_version + 1
            WHERE id = #{postId} AND unit_id = #{unitId}
            """)
    void updatePost(@Param("postId") long postId, @Param("unitId") long unitId, @Param("title") String title,
                    @Param("categoryId") long categoryId, @Param("description") String description,
                    @Param("eligibility") String eligibility);

    @Insert("""
            INSERT INTO job_terms (post_id, revision_no, review_type, location_version_id, wage_rate_id,
                hourly_rate, subsidy_amount, subsidy_rule, subsidy_min_minutes, status)
            VALUES (#{postId}, #{revision}, #{type}, #{locationVersionId}, #{wageRateId},
                #{hourlyRate}, #{amount}, #{rule}, #{minutes}, 'DRAFT')
            """)
    void addTerms(@Param("postId") long postId, @Param("revision") int revision, @Param("type") String type,
                  @Param("locationVersionId") long locationVersionId, @Param("wageRateId") Long wageRateId,
                  @Param("hourlyRate") BigDecimal hourlyRate, @Param("amount") BigDecimal amount,
                  @Param("rule") String rule, @Param("minutes") Integer minutes);

    @Update("""
            UPDATE job_terms SET status = 'PENDING', proposal_snapshot_json = #{snapshot},
                submitted_at = #{now}, submitted_by_id = #{actor} WHERE id = #{id} AND status = 'DRAFT'
            """)
    int submitTerms(@Param("id") long id, @Param("actor") long actor,
                    @Param("now") LocalDateTime now, @Param("snapshot") String snapshot);

    @Update("UPDATE job_post SET status = #{status}, row_version = row_version + 1 WHERE id = #{id} AND unit_id = #{unitId}")
    void status(@Param("id") long postId, @Param("unitId") long unitId, @Param("status") String status);

    @Update("""
            UPDATE job_terms SET status = #{status}, reviewed_at = #{now}, reviewed_by_id = #{actor},
               review_note = #{reason}, is_hardship_priority = #{hardship}
            WHERE id = #{id} AND status = 'PENDING'
            """)
    int decide(@Param("id") long id, @Param("status") String status, @Param("actor") long actor,
               @Param("now") LocalDateTime now, @Param("reason") String reason, @Param("hardship") boolean hardship);

    @Update("""
            UPDATE job_post SET active_terms_id = #{termsId},
               status = IF(status = 'UNPUBLISHED', 'UNPUBLISHED', 'PUBLISHED'),
               published_at = COALESCE(published_at, #{now}), row_version = row_version + 1
            WHERE id = #{id} AND unit_id = #{unitId}
            """)
    void activate(@Param("id") long postId, @Param("unitId") long unitId, @Param("termsId") long termsId,
                  @Param("now") LocalDateTime now);

    @Update("""
            UPDATE waitlist_invitation i JOIN shift_application a ON a.id = i.application_id
            JOIN job_shift s ON s.id = a.shift_id SET i.status = 'CLOSED', i.close_reason = '岗位已下架'
            WHERE s.post_id = #{postId} AND i.status = 'PENDING'
            """)
    void closePostInvitations(@Param("postId") long postId);

    @Update("""
            UPDATE shift_application a JOIN job_shift s ON s.id = a.shift_id
            SET a.status = 'CLOSED', a.close_reason = '岗位已下架'
            WHERE s.post_id = #{postId} AND a.status IN ('PENDING', 'WAITLISTED')
            """)
    void closePostApplications(@Param("postId") long postId);

    @Select("""
            SELECT user_id FROM employer_member WHERE unit_id = #{unitId} AND status = 'ACTIVE' ORDER BY user_id
            """)
    List<Long> activeUnitMembers(@Param("unitId") long unitId);

    @Insert("""
            INSERT INTO job_shift (post_id, start_at, end_at, capacity, apply_deadline_at)
            VALUES (#{postId}, #{startAt}, #{endAt}, #{capacity}, #{deadline})
            """)
    void addShift(@Param("postId") long postId, @Param("startAt") LocalDateTime startAt,
                  @Param("endAt") LocalDateTime endAt, @Param("capacity") int capacity,
                  @Param("deadline") LocalDateTime deadline);

    @Select(SHIFT_COLUMNS + " WHERE s.id = #{id} AND p.unit_id = #{unitId}")
    Shift employerShift(@Param("id") long id, @Param("unitId") long unitId);

    @Select(SHIFT_COLUMNS + " WHERE s.id = #{id} AND s.post_id = #{postId}")
    Shift shift(@Param("id") long id, @Param("postId") long postId);

    @Select(SHIFT_COLUMNS + " WHERE s.id = #{id}")
    Shift shiftById(@Param("id") long id);

    @Select("<script>" + SHIFT_COLUMNS + """
            WHERE p.status = 'PUBLISHED' AND s.post_id IN
            <foreach collection="postIds" item="id" open="(" separator="," close=")">#{id}</foreach>
            AND
            """ + PUBLIC_SHIFT_CONDITION + " ORDER BY s.post_id, s.start_at, s.id</script>")
    List<Shift> publicShifts(@Param("postIds") List<Long> postIds, @Param("from") LocalDateTime from,
                             @Param("to") LocalDateTime to, @Param("now") LocalDateTime now);

    @Select("<script>" + SHIFT_COLUMNS + " WHERE s.status = 'SCHEDULED' AND s.apply_deadline_at &gt; #{now}"
            + SHIFT_FILTER + " ORDER BY s.start_at, s.id</script>")
    List<Shift> visibleShifts(@Param("postId") long postId, @Param("from") LocalDateTime from,
                              @Param("to") LocalDateTime to, @Param("now") LocalDateTime now,
                              @Param("unitId") Long unitId, @Param("status") String status);

    @Select("<script>" + SHIFT_COLUMNS + " WHERE 1 = 1 " + SHIFT_FILTER +
            " ORDER BY s.start_at, s.id LIMIT #{limit} OFFSET #{offset}</script>")
    List<Shift> employerShifts(@Param("unitId") long unitId, @Param("postId") Long postId,
                               @Param("from") LocalDateTime from, @Param("to") LocalDateTime to,
                               @Param("status") String status, @Param("now") LocalDateTime now,
                               @Param("limit") int limit, @Param("offset") long offset);

    @Select("<script>SELECT COUNT(*) FROM job_shift s JOIN job_post p ON p.id=s.post_id WHERE 1 = 1 " + SHIFT_FILTER + "</script>")
    long countEmployerShifts(@Param("unitId") long unitId, @Param("postId") Long postId,
                             @Param("from") LocalDateTime from, @Param("to") LocalDateTime to,
                             @Param("status") String status, @Param("now") LocalDateTime now);

    String REVIEW_FILTER = """
            JOIN job_post p ON p.id = t.post_id WHERE t.submitted_at IS NOT NULL
            <if test="unitId != null">AND p.unit_id = #{unitId}</if>
            <if test="status != null">AND t.status = #{status}</if>
            """;

    @Select("<script>" + TERMS_COLUMNS + REVIEW_FILTER +
            " ORDER BY t.submitted_at DESC, t.id DESC LIMIT #{limit} OFFSET #{offset}</script>")
    List<Terms> reviews(@Param("unitId") Long unitId, @Param("status") String status,
                        @Param("limit") int limit, @Param("offset") long offset);

    @Select("<script>SELECT COUNT(*) FROM job_terms t " + REVIEW_FILTER + "</script>")
    long countReviews(@Param("unitId") Long unitId, @Param("status") String status);

    @Select("SELECT unit_id FROM job_post WHERE id = #{id}")
    Long unitForPost(@Param("id") long postId);
}
