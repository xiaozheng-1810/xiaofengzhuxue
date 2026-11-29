package com.xiaofengzhuxue.attendance.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class MissingAttendanceJob {
    private static final Logger log = LoggerFactory.getLogger(MissingAttendanceJob.class);
    private final AttendanceService attendance;

    public MissingAttendanceJob(AttendanceService attendance) {
        this.attendance = attendance;
    }

    @Scheduled(fixedDelayString = "${app.attendance-scan-ms:60000}")
    public void checkMissingActions() {
        for (var item : attendance.dueCases()) {
            try {
                attendance.markMissing(item);
            } catch (RuntimeException failure) {
                log.warn("考勤 {} 缺卡检查稍后重试，原因 {}", item.id(), failure.getClass().getSimpleName());
            }
        }
    }
}
