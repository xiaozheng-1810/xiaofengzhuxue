package com.xiaofengzhuxue.workhour.service;

import com.xiaofengzhuxue.attendance.entity.AttendanceRows.Case;
import com.xiaofengzhuxue.common.web.BusinessTime;
import com.xiaofengzhuxue.notice.mapper.NoticeMapper;
import com.xiaofengzhuxue.workhour.mapper.InShiftWorkMapper;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class InShiftWorkService {
    private final InShiftWorkMapper work;
    private final NoticeMapper notices;

    public InShiftWorkService(InShiftWorkMapper work, NoticeMapper notices) {
        this.work = work;
        this.notices = notices;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void generate(Case attendance, LocalDateTime now) {
        boolean verified = "VERIFIED".equals(attendance.status());
        if (!verified && !"NO_SHOW".equals(attendance.status())) return;
        for (var month : BusinessTime.months(attendance.startAt(), attendance.endAt())) {
            if (work.existing(attendance.assignmentId(), month.atDay(1)) != null) continue;
            var start = later(attendance.startAt(), BusinessTime.beginning(month));
            var end = earlier(attendance.endAt(), BusinessTime.beginning(month.plusMonths(1)));
            if (verified) {
                start = later(start, attendance.verifiedInAt());
                end = earlier(end, attendance.verifiedOutAt());
            }
            int minutes = verified && end.isAfter(start) ? Math.toIntExact(ChronoUnit.MILLIS.between(start, end) / 60000) : 0;
            work.work(attendance.assignmentId(), attendance.studentId(), attendance.unitId(), month.atDay(1));
            long id = work.generated();
            work.initialize(id, attendance.verifiedInAt(), attendance.verifiedOutAt(), minutes, now);
            long revision = work.generated();
            if (verified && end.isAfter(start)) work.segment(revision, start, end, "ATTENDANCE", null);
            notices.send(attendance.userId(), "work-hours:" + id, "WORK_HOURS_CONFIRM", "班内工时待确认",
                    "本班次已生成工时，可查看并确认", "WORK_HOURS", id);
        }
    }

    private static LocalDateTime later(LocalDateTime first, LocalDateTime second) { return first.isAfter(second) ? first : second; }
    private static LocalDateTime earlier(LocalDateTime first, LocalDateTime second) { return first.isBefore(second) ? first : second; }
}
