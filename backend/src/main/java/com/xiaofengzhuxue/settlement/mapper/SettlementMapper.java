package com.xiaofengzhuxue.settlement.mapper;

import com.xiaofengzhuxue.settlement.entity.SettlementRows.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.*;

@Mapper
public interface SettlementMapper {
    String BILL="SELECT b.id,b.student_id,b.work_month,b.student_name_snapshot AS student_name,b.student_no_snapshot AS student_no FROM settlement_bill b";
    String VISIBLE_BILL = """
            <if test="student != null">AND b.student_id=#{student}</if>
            <if test="published">
                AND EXISTS (SELECT 1 FROM settlement_posting s JOIN settlement_item i ON i.posting_id=s.id
                    WHERE s.bill_id=b.id AND s.status IN ('PUBLISHED','FINALIZED')
                    <if test="unit != null">AND i.unit_id=#{unit}</if>)
            </if>
            <if test="!published and unit != null">
                AND EXISTS (SELECT 1 FROM settlement_posting s JOIN settlement_item i ON i.posting_id=s.id
                    WHERE s.bill_id=b.id AND i.unit_id=#{unit})
            </if>
            """;
    String BILL_FILTER = """
            WHERE 1=1
            <if test="month != null">AND b.work_month=#{month}</if>
            <if test="status != null">
              AND EXISTS (SELECT 1 FROM settlement_posting p WHERE p.bill_id=b.id AND p.sequence_no=1 AND p.status=#{status})
            </if>
            """ + VISIBLE_BILL;
    String POSTING = "SELECT id,bill_id,sequence_no,kind,status,supplement_reason,published_at,appeal_deadline_at,finalized_at FROM settlement_posting";
    String ITEM = """
            SELECT i.id,i.posting_id,i.unit_id,i.post_id,i.unit_name_snapshot AS unit_name,
                   i.post_title_snapshot AS post_title,i.hourly_rate,i.payable_minutes,i.wage_amount,i.subsidy_amount
            FROM settlement_item i
            """;
    String ASSIGNMENT = """
            SELECT a.id AS assignment_id,a.student_id,p.unit_id,p.id AS post_id,u.name AS unit_name,p.title AS post_title,
                   t.hourly_rate,t.subsidy_amount,t.subsidy_rule,t.subsidy_min_minutes,s.start_at,s.end_at,c.status AS attendance_status,
                   c.verified_in_at,c.verified_out_at
            FROM shift_assignment a JOIN job_shift s ON s.id=a.shift_id JOIN job_post p ON p.id=s.post_id
            JOIN employer_unit u ON u.id=p.unit_id JOIN job_terms t ON t.id=a.terms_id
            LEFT JOIN attendance_case c ON c.assignment_id=a.id
            """;
    String REVISION = """
            SELECT r.id,w.id AS work_hours_id,w.assignment_id,w.student_id,w.work_month,r.status,r.actual_minutes,r.payable_minutes
            FROM work_hour_revision r JOIN work_hour w ON w.id=r.work_hour_id
            """;
    String CURRENT_REVISION="r.revision_no=(SELECT MAX(x.revision_no) FROM work_hour_revision x WHERE x.work_hour_id=w.id)";
    String APPEAL = """
            SELECT a.id,a.item_id,i.posting_id,p.bill_id,a.student_id,i.unit_id,a.request_reason,a.status,a.submitted_at,
                   a.unit_review_note,a.unit_reviewed_at,a.decision_code,a.decision_note,a.decided_at
            FROM settlement_appeal a JOIN settlement_item i ON i.id=a.item_id
            JOIN settlement_posting p ON p.id=i.posting_id JOIN settlement_bill b ON b.id=p.bill_id
            """;
    String APPEAL_FILTER = """
            <if test="student != null">AND a.student_id=#{student}</if>
            <if test="unit != null">AND i.unit_id=#{unit}</if>
            <if test="month != null">AND b.work_month=#{month}</if>
            <if test="status != null">AND a.status=#{status}</if>
            <if test="bill != null">AND b.id=#{bill}</if>
            """;
    String ADJUSTMENT = """
            SELECT d.id,d.appeal_id,a.item_id,d.before_json,d.after_json,d.delta_amount,
                   d.decision_reason,d.decided_by_id,d.decided_at
            FROM settlement_adjustment d JOIN settlement_appeal a ON a.id=d.appeal_id
            JOIN settlement_item i ON i.id=a.item_id
            """;

    @Select("SELECT LAST_INSERT_ID()")
    long generated();

    @Select("SELECT id,user_id,real_name,student_no FROM student WHERE id=#{id} AND qualification_status='APPROVED'")
    Student student(@Param("id") long id);

    @Select("<script>"+BILL+" WHERE b.id=#{id} "+VISIBLE_BILL+"</script>")
    Bill bill(@Param("id") long id,@Param("student") Long student,@Param("unit") Long unit,@Param("published") boolean published);

    @Select(BILL+" WHERE b.student_id=#{student} AND b.work_month=#{month}")
    Bill studentBill(@Param("student") long student,@Param("month") LocalDate month);

    @Select("<script>"+BILL+" "+BILL_FILTER+" ORDER BY b.work_month DESC,b.id DESC LIMIT #{limit} OFFSET #{offset}</script>")
    List<Bill> bills(@Param("student") Long student,@Param("unit") Long unit,@Param("month") LocalDate month,
                     @Param("status") String status,@Param("published") boolean published,
                     @Param("limit") int limit,@Param("offset") long offset);

    @Select("<script>SELECT COUNT(*) FROM settlement_bill b "+BILL_FILTER+"</script>")
    long countBills(@Param("student") Long student,@Param("unit") Long unit,@Param("month") LocalDate month,
                    @Param("status") String status,@Param("published") boolean published);

    @Insert("""
            INSERT INTO settlement_bill(bill_no,student_id,work_month,student_name_snapshot,student_no_snapshot,generated_by_id)
            VALUES(#{number},#{student},#{month},#{name},#{studentNo},#{actor})
            """)
    void createBill(@Param("number") String number,@Param("student") long student,@Param("month") LocalDate month,
                    @Param("name") String name,@Param("studentNo") String studentNo,@Param("actor") long actor);

    @Select(POSTING+" WHERE bill_id=#{id} ORDER BY sequence_no")
    List<Posting> postings(@Param("id") long bill);

    @Select(POSTING+" WHERE id=#{id}")
    Posting posting(@Param("id") long id);

    @Select("SELECT id FROM settlement_posting WHERE id=#{id} FOR UPDATE")
    Long lockPosting(@Param("id") long id);

    @Select(POSTING+" WHERE bill_id=#{bill} AND sequence_no=1")
    Posting original(@Param("bill") long bill);

    @Insert("""
            INSERT INTO settlement_posting(bill_id,sequence_no,kind,status,created_by_id,supplement_reason)
            VALUES(#{bill},#{sequence},#{kind},'DRAFT',#{actor},#{reason})
            """)
    void addPosting(@Param("bill") long bill,@Param("sequence") int sequence,@Param("kind") String kind,
                    @Param("actor") long actor,@Param("reason") String reason);

    @Select("<script>"+ITEM+" WHERE i.posting_id=#{posting} <if test='unit != null'>AND i.unit_id=#{unit}</if> ORDER BY i.id</script>")
    List<Item> items(@Param("posting") long posting,@Param("unit") Long unit);

    @Select(ITEM+" WHERE i.id=#{id} AND i.posting_id=#{posting}")
    Item item(@Param("id") long id,@Param("posting") long posting);

    @Insert("""
            INSERT INTO settlement_item(posting_id,unit_id,post_id,unit_name_snapshot,post_title_snapshot,hourly_rate,
                payable_minutes,wage_amount,subsidy_amount) VALUES(#{posting},#{unit},#{post},#{unitName},#{title},
                #{rate},#{minutes},#{wages},#{subsidy})
            """)
    void addItem(@Param("posting") long posting,@Param("unit") long unit,@Param("post") long post,
                 @Param("unitName") String unitName,@Param("title") String title,@Param("rate") BigDecimal rate,
                 @Param("minutes") long minutes,@Param("wages") BigDecimal wages,@Param("subsidy") BigDecimal subsidy);

    @Insert("""
            INSERT INTO settlement_work_source(item_id,work_revision_id,adjustment_id,previous_source_id,included_minutes)
            VALUES(#{item},#{revision},#{adjustment},#{previous},#{minutes})
            """)
    void addWorkSource(@Param("item") long item,@Param("revision") long revision,@Param("adjustment") Long adjustment,
                       @Param("previous") Long previous,@Param("minutes") int minutes);

    @Insert("""
            INSERT INTO settlement_subsidy_source(item_id,assignment_id,entry_no,adjustment_id,subsidy_rule,
                subsidy_min_minutes,subsidy_delta_amount) VALUES(#{item},#{assignment},#{number},#{adjustment},
                #{rule},#{threshold},#{amount})
            """)
    void addSubsidySource(@Param("item") long item,@Param("assignment") long assignment,@Param("number") int number,
                          @Param("adjustment") Long adjustment,@Param("rule") String rule,@Param("threshold") Integer threshold,
                          @Param("amount") BigDecimal amount);

    @Select("SELECT COALESCE(MAX(entry_no),0) FROM settlement_subsidy_source WHERE assignment_id=#{assignment}")
    int lastSubsidyNumber(@Param("assignment") long assignment);

    @Delete("DELETE x FROM settlement_work_source x JOIN settlement_item i ON i.id=x.item_id WHERE i.posting_id=#{id}")
    void clearWorkSources(@Param("id") long posting);

    @Delete("DELETE x FROM settlement_subsidy_source x JOIN settlement_item i ON i.id=x.item_id WHERE i.posting_id=#{id}")
    void clearSubsidySources(@Param("id") long posting);

    @Delete("DELETE FROM settlement_item WHERE posting_id=#{id}")
    void clearItems(@Param("id") long posting);

    @Select(ASSIGNMENT+"""
            WHERE a.student_id=#{student} AND a.status='ACTIVE' AND (
                (s.start_at < #{to} AND s.end_at > #{from}) OR
                EXISTS (SELECT 1 FROM work_hour w WHERE w.assignment_id=a.id AND w.work_month=#{month})
            ) ORDER BY a.id
            """)
    List<Assignment> eligibleAssignments(@Param("student") long student,@Param("month") LocalDate month,
                                          @Param("from") LocalDateTime from,@Param("to") LocalDateTime to);

    @Select(ASSIGNMENT+" WHERE a.id=#{assignment} AND a.student_id=#{student} AND a.status='ACTIVE'")
    Assignment assignment(@Param("assignment") long assignment,@Param("student") long student);

    @Select(REVISION+" WHERE w.assignment_id=#{assignment} AND w.work_month=#{month} AND "+CURRENT_REVISION)
    Revision current(@Param("assignment") long assignment,@Param("month") LocalDate month);

    @Select(REVISION+" WHERE r.id=#{id} AND w.student_id=#{student} AND w.work_month=#{month} AND "+CURRENT_REVISION)
    Revision version(@Param("id") long revision,@Param("student") long student,@Param("month") LocalDate month);

    @Select(REVISION+" WHERE w.assignment_id=#{assignment} AND "+CURRENT_REVISION+" ORDER BY w.work_month")
    List<Revision> assignmentWork(@Param("assignment") long assignment);

    @Select("SELECT id FROM settlement_work_source WHERE work_revision_id=#{id}")
    Long source(@Param("id") long revision);

    @Select("""
            SELECT x.id FROM settlement_work_source x JOIN work_hour_revision r ON r.id=x.work_revision_id
            JOIN settlement_item i ON i.id=x.item_id JOIN settlement_posting p ON p.id=i.posting_id
            WHERE r.work_hour_id=#{id} AND p.status<>'DRAFT' ORDER BY x.id DESC LIMIT 1
            """)
    Long previousSource(@Param("id") long workHoursId);

    @Select("""
            SELECT COALESCE(SUM(x.included_minutes),0) FROM settlement_work_source x
            JOIN work_hour_revision r ON r.id=x.work_revision_id JOIN settlement_item i ON i.id=x.item_id
            JOIN settlement_posting p ON p.id=i.posting_id
            WHERE r.work_hour_id=#{id} AND p.status<>'DRAFT'
            """)
    int existingMinutes(@Param("id") long workHoursId);

    @Select("""
            SELECT COALESCE(SUM(x.included_minutes),0) FROM settlement_work_source x
            JOIN settlement_item i ON i.id=x.item_id JOIN settlement_posting p ON p.id=i.posting_id
            WHERE p.bill_id=#{bill} AND i.post_id=#{post} AND i.hourly_rate=#{rate} AND p.status<>'DRAFT'
            """)
    long groupMinutes(@Param("bill") long bill,@Param("post") long post,@Param("rate") BigDecimal rate);

    @Select("""
            SELECT COALESCE(SUM(x.subsidy_delta_amount),0.00) FROM settlement_subsidy_source x
            JOIN settlement_item i ON i.id=x.item_id JOIN settlement_posting p ON p.id=i.posting_id
            WHERE x.assignment_id=#{id} AND p.status<>'DRAFT'
            """)
    BigDecimal appliedSubsidy(@Param("id") long assignment);

    @Select("""
            SELECT s.work_revision_id FROM settlement_work_source s JOIN settlement_item i ON i.id=s.item_id
            WHERE i.posting_id=#{posting} ORDER BY s.id
            """)
    List<Long> postingRevisionIds(@Param("posting") long posting);

    @Select("SELECT id,duration_hours FROM publication_policy ORDER BY configured_at DESC,id DESC LIMIT 1")
    Policy policy();

    @Update("""
            UPDATE settlement_posting SET status='PUBLISHED',publication_policy_id=#{policy},duration_hours=#{hours},
                published_by_id=#{actor},published_at=#{now},appeal_deadline_at=#{deadline}
            WHERE id=#{id} AND status='DRAFT'
            """)
    int publish(@Param("id") long posting,@Param("policy") Long policy,@Param("hours") int hours,
                 @Param("actor") long actor,@Param("now") LocalDateTime now,@Param("deadline") LocalDateTime deadline);

    @Select("""
            SELECT COUNT(*) FROM settlement_appeal a JOIN settlement_item i ON i.id=a.item_id
            WHERE i.posting_id=#{id} AND a.status<>'DECIDED'
            """)
    int pendingAppeals(@Param("id") long posting);

    @Update("""
            UPDATE settlement_posting SET status='FINALIZED',finalized_by_id=#{actor},finalized_at=#{now}
            WHERE id=#{id} AND status='PUBLISHED'
            """)
    int finalize(@Param("id") long posting,@Param("actor") long actor,@Param("now") LocalDateTime now);

    @Select("<script>"+APPEAL+" WHERE a.id=#{id} "+APPEAL_FILTER+"</script>")
    Appeal appeal(@Param("id") long id,@Param("student") Long student,@Param("unit") Long unit,
                  @Param("month") LocalDate month,@Param("status") String status,@Param("bill") Long bill);

    @Select("<script>"+APPEAL+" WHERE 1=1 "+APPEAL_FILTER+" ORDER BY a.submitted_at DESC,a.id DESC LIMIT #{limit} OFFSET #{offset}</script>")
    List<Appeal> appeals(@Param("student") Long student,@Param("unit") Long unit,@Param("month") LocalDate month,
                         @Param("status") String status,@Param("bill") Long bill,@Param("limit") int limit,@Param("offset") long offset);

    @Select("<script>SELECT COUNT(*) FROM ("+APPEAL+" WHERE 1=1 "+APPEAL_FILTER+") visible_appeals</script>")
    long countAppeals(@Param("student") Long student,@Param("unit") Long unit,@Param("month") LocalDate month,
                      @Param("status") String status,@Param("bill") Long bill);

    @Insert("""
            INSERT INTO settlement_appeal(item_id,student_id,status,request_reason,submitted_at)
            VALUES(#{item},#{student},'PENDING_UNIT',#{reason},#{now})
            """)
    void submitAppeal(@Param("item") long item,@Param("student") long student,
                      @Param("reason") String reason,@Param("now") LocalDateTime now);

    @Update("""
            UPDATE settlement_appeal SET status='PENDING_CENTER',unit_reviewed_by_id=#{actor},
                unit_reviewed_at=#{now},unit_review_note=#{opinion} WHERE id=#{id} AND status='PENDING_UNIT'
            """)
    int unitReview(@Param("id") long id,@Param("actor") long actor,@Param("now") LocalDateTime now,@Param("opinion") String opinion);

    @Update("""
            UPDATE settlement_appeal SET status='DECIDED',decided_by_id=#{actor},decided_at=#{now},
                decision_code=#{decision},decision_note=#{reason} WHERE id=#{id} AND status='PENDING_CENTER'
            """)
    int decideAppeal(@Param("id") long id,@Param("actor") long actor,@Param("now") LocalDateTime now,
                     @Param("decision") String decision,@Param("reason") String reason);

    @Insert("""
            INSERT INTO settlement_adjustment(appeal_id,before_json,after_json,delta_amount,decision_reason,decided_by_id,decided_at)
            VALUES(#{appeal},#{before},#{after},#{delta},#{reason},#{actor},#{now})
            """)
    void adjust(@Param("appeal") long appeal,@Param("before") String before,@Param("after") String after,
                @Param("delta") BigDecimal delta,@Param("reason") String reason,@Param("actor") long actor,@Param("now") LocalDateTime now);

    @Select(ADJUSTMENT+" WHERE d.appeal_id=#{id}")
    Adjustment adjustment(@Param("id") long appeal);

    @Select(ADJUSTMENT+" WHERE a.item_id=#{id} ORDER BY d.id")
    List<Adjustment> itemAdjustments(@Param("id") long item);

    @Select("<script>"+BILL+" WHERE b.work_month=#{month} AND EXISTS (SELECT 1 FROM settlement_posting p " +
            "JOIN settlement_item i ON i.posting_id=p.id WHERE p.bill_id=b.id AND p.status='FINALIZED' "+
            "<if test='unit != null'>AND i.unit_id=#{unit}</if>) ORDER BY b.id</script>")
    List<Bill> exportBills(@Param("month") LocalDate month,@Param("unit") Long unit);
}
