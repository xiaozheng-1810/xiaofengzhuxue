package com.xiaofengzhuxue.report.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.xiaofengzhuxue.common.api.PageResponse;
import java.time.OffsetDateTime;

public final class ReportDto {
    private ReportDto() {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Row(String unitId, String unitName, String postId, String postTitle, String studentId,
                      String studentName, String shiftId, OffsetDateTime startAt, OffsetDateTime endAt,
                      Long hiredCount, Long verifiedMinutes, Long payableMinutes, String wages,
                      String subsidyAmount, String amount) {}

    public record Summary(long hiredCount, long verifiedMinutes, long payableMinutes,
                          String wages, String subsidyAmount, String amount) {}
    public record Report(String month, Summary summary, PageResponse<Row> rows) {}
}
