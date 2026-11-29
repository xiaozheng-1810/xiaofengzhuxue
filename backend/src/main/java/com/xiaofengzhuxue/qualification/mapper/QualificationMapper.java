package com.xiaofengzhuxue.qualification.mapper;

import com.xiaofengzhuxue.qualification.entity.QualificationApplication;
import com.xiaofengzhuxue.qualification.entity.ProofFile;
import com.xiaofengzhuxue.qualification.entity.StudentProfile;
import java.util.List;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface QualificationMapper {
    String APPLICATIONS = """
            SELECT v.id, v.student_id AS subject_id, s.user_id, v.revision_no, 'STUDENT' AS type,
                   v.status, v.submitted_at, v.reviewed_at, v.reviewed_by_id, v.review_note,
                   v.submitted_name, v.submitted_student_no, v.submitted_college_id, NULL AS unit_type_id,
                   NULL AS unit_type_code, NULL AS contact_name, NULL AS contact_phone, NULL AS proof_id
            FROM student_verification v JOIN student s ON s.id = v.student_id
            UNION ALL
            SELECT v.id, v.unit_id, v.submitted_by_id, v.revision_no, 'EMPLOYER',
                   v.status, v.submitted_at, v.reviewed_at, v.reviewed_by_id, v.review_note,
                   v.submitted_name, NULL, NULL, v.submitted_unit_type_id, d.item_code,
                   v.submitted_contact_name, v.submitted_contact, v.proof_file_id
            FROM unit_verification v JOIN sys_dict_item d ON d.id = v.submitted_unit_type_id
            """;
    String FILTERS = """
            <where>
                <if test="type != null">AND type = #{type}</if>
                <if test="status != null">AND status = #{status}</if>
            </where>
            """;

    @Select("SELECT LAST_INSERT_ID()")
    long lastInsertId();

    @Select("""
            SELECT id FROM sys_dict_item
            WHERE id = #{id} AND dict_code = 'COLLEGE' AND status = 'ACTIVE'
            FOR SHARE
            """)
    Long activeCollege(@Param("id") long id);

    @Select("SELECT label FROM sys_dict_item WHERE id = #{id} AND dict_code = 'COLLEGE'")
    String collegeName(@Param("id") long id);

    @Select("""
            SELECT id FROM sys_dict_item
            WHERE item_code = #{code} AND dict_code = 'UNIT_TYPE' AND status = 'ACTIVE'
            FOR SHARE
            """)
    Long activeUnitType(@Param("code") String code);

    @Insert("INSERT INTO student (user_id, real_name, qualification_status) VALUES (#{userId}, #{name}, 'PENDING')")
    void createStudent(@Param("userId") long userId, @Param("name") String name);

    @Insert("""
            INSERT INTO student_verification (student_id, revision_no, submitted_name, submitted_student_no,
                submitted_college_id, status, submitted_at)
            VALUES (#{studentId}, #{revision}, #{name}, #{studentNo}, #{collegeId}, 'PENDING', UTC_TIMESTAMP(3))
            """)
    void submitStudent(@Param("studentId") long studentId, @Param("revision") int revision,
                       @Param("name") String name, @Param("studentNo") String studentNo,
                       @Param("collegeId") long collegeId);

    @Insert("""
            INSERT INTO employer_unit (name, unit_type_id, contact_name, contact, qualification_status)
            VALUES (#{name}, #{unitTypeId}, #{contactName}, #{contact}, 'PENDING')
            """)
    void createUnit(@Param("name") String name, @Param("unitTypeId") long unitTypeId,
                    @Param("contactName") String contactName, @Param("contact") String contact);

    @Insert("INSERT INTO employer_member (unit_id, user_id, status) VALUES (#{unitId}, #{userId}, 'ACTIVE')")
    void addUnitMember(@Param("unitId") long unitId, @Param("userId") long userId);

    @Insert("""
            INSERT INTO unit_verification (unit_id, revision_no, submitted_name, submitted_unit_type_id,
                submitted_contact_name, submitted_contact, proof_file_id, status, submitted_by_id, submitted_at)
            VALUES (#{unitId}, #{revision}, #{name}, #{unitTypeId}, #{contactName}, #{contact},
                    #{proofId}, 'PENDING', #{userId}, UTC_TIMESTAMP(3))
            """)
    void submitUnit(@Param("unitId") long unitId, @Param("revision") int revision, @Param("name") String name,
                    @Param("unitTypeId") long unitTypeId, @Param("contactName") String contactName,
                    @Param("contact") String contact, @Param("proofId") Long proofId, @Param("userId") long userId);

    @Select("SELECT id FROM student WHERE user_id = #{userId}")
    Long studentId(@Param("userId") long userId);

    @Select("SELECT id FROM student WHERE id = #{id} FOR UPDATE")
    Long lockStudent(@Param("id") long id);

    @Select("SELECT id FROM employer_unit WHERE id = #{id} FOR UPDATE")
    Long lockUnit(@Param("id") long id);

    @Select("SELECT * FROM (" + APPLICATIONS + ") a WHERE type = #{type} AND id = #{id}")
    QualificationApplication find(@Param("type") String type, @Param("id") long id);

    @Select("SELECT * FROM (" + APPLICATIONS + ") a WHERE type = #{type} AND subject_id = #{subjectId}"
            + " ORDER BY revision_no DESC LIMIT 1")
    QualificationApplication latest(@Param("type") String type, @Param("subjectId") long subjectId);

    @Select("SELECT * FROM (" + APPLICATIONS + ") a WHERE type = #{type} AND subject_id = #{subjectId}"
            + " AND revision_no <= #{revision} ORDER BY revision_no")
    List<QualificationApplication> history(@Param("type") String type, @Param("subjectId") long subjectId,
                                           @Param("revision") int revision);

    @Select("<script>SELECT * FROM (" + APPLICATIONS + ") a " + FILTERS + """
            ORDER BY submitted_at DESC, id DESC, type
            LIMIT #{limit} OFFSET #{offset}
            </script>
            """)
    List<QualificationApplication> list(@Param("type") String type, @Param("status") String status,
                                        @Param("limit") int limit, @Param("offset") long offset);

    @Select("<script>SELECT COUNT(*) FROM (" + APPLICATIONS + ") a " + FILTERS + "</script>")
    long count(@Param("type") String type, @Param("status") String status);

    @Update("""
            UPDATE student_verification SET status = #{status}, reviewed_by_id = #{reviewer},
                reviewed_at = UTC_TIMESTAMP(3), review_note = #{reason} WHERE id = #{id} AND status = 'PENDING'
            """)
    int reviewStudent(@Param("id") long id, @Param("status") String status,
                      @Param("reviewer") long reviewer, @Param("reason") String reason);

    @Update("""
            UPDATE unit_verification SET status = #{status}, reviewed_by_id = #{reviewer},
                reviewed_at = UTC_TIMESTAMP(3), review_note = #{reason} WHERE id = #{id} AND status = 'PENDING'
            """)
    int reviewUnit(@Param("id") long id, @Param("status") String status,
                   @Param("reviewer") long reviewer, @Param("reason") String reason);

    @Update("""
            UPDATE student SET qualification_status = 'APPROVED', real_name = #{name},
                student_no = #{studentNo}, college_id = #{collegeId} WHERE id = #{id}
            """)
    void approveStudent(@Param("id") long id, @Param("name") String name,
                        @Param("studentNo") String studentNo, @Param("collegeId") long collegeId);

    @Update("UPDATE student SET qualification_status = #{status} WHERE id = #{id}")
    void studentStatus(@Param("id") long id, @Param("status") String status);

    @Select("SELECT is_hardship FROM student WHERE id=#{id} AND qualification_status='APPROVED'")
    Boolean hardship(@Param("id") long studentId);

    @Update("UPDATE student SET is_hardship=#{recognized} WHERE id=#{id} AND qualification_status='APPROVED'")
    void hardshipUpdate(@Param("id") long studentId,@Param("recognized") boolean recognized);

    @Update("""
            UPDATE employer_unit SET qualification_status = 'APPROVED', name = #{name},
                unit_type_id = #{unitTypeId}, contact_name = #{contactName}, contact = #{contact} WHERE id = #{id}
            """)
    void approveUnit(@Param("id") long id, @Param("name") String name, @Param("unitTypeId") long unitTypeId,
                     @Param("contactName") String contactName, @Param("contact") String contact);

    @Update("UPDATE employer_unit SET qualification_status = #{status} WHERE id = #{id}")
    void unitStatus(@Param("id") long id, @Param("status") String status);

    @Update("UPDATE sys_user SET display_name = #{name} WHERE id = #{userId}")
    void displayName(@Param("userId") long userId, @Param("name") String name);

    @Select("SELECT id, student_no, college_id, contact FROM student WHERE user_id = #{userId}")
    StudentProfile studentProfile(@Param("userId") long userId);

    @Update("UPDATE student SET contact = #{contact} WHERE user_id = #{userId}")
    int updateContact(@Param("userId") long userId, @Param("contact") String contact);

    @Insert("""
            INSERT INTO stored_file (storage_key, original_name, content_type, size_bytes, sha256, purpose, uploaded_by_id)
            VALUES (#{key}, #{name}, #{mediaType}, #{size}, #{digest}, 'UNIT_PROOF', #{actor})
            """)
    void storeProof(@Param("key") String key, @Param("name") String name, @Param("mediaType") String mediaType,
                    @Param("size") int size, @Param("digest") byte[] digest, @Param("actor") long actor);

    @Select("SELECT id, storage_key, original_name, content_type, size_bytes FROM stored_file WHERE id = #{id} AND purpose = 'UNIT_PROOF'")
    ProofFile proof(@Param("id") long id);
}
