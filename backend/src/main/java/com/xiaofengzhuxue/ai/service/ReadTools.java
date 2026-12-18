package com.xiaofengzhuxue.ai.service;

import com.xiaofengzhuxue.ai.dto.AiDto.Action;
import com.xiaofengzhuxue.common.api.WireValues;
import com.xiaofengzhuxue.identity.service.SessionPrincipal;
import com.xiaofengzhuxue.rules.service.BusinessRulesService;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

/** Tool results are sent to the authenticated browser, never back to the model. */
public final class ReadTools {
    private final SessionPrincipal actor;
    private Action action;

    ReadTools(SessionPrincipal actor) {
        this.actor = actor;
    }

    Action result() { return action; }

    @Tool(description = "检索公开校园岗位，按对话保留已有条件。日期传带 +08:00 的 ISO 日期时间。")
    public void posts(@ToolParam(required = false) String keyword, @ToolParam(required = false) String postNo,
                      @ToolParam(required = false) String categoryId, @ToolParam(required = false) String locationId,
                      @ToolParam(required = false) String from, @ToolParam(required = false) String to) {
        var filters = new LinkedHashMap<String,String>();
        put(filters, "keyword", keyword, 160);
        put(filters, "postNo", postNo, 64);
        if (categoryId != null && !categoryId.isBlank()) filters.put("categoryId", Long.toString(WireValues.id(categoryId)));
        if (locationId != null && !locationId.isBlank()) filters.put("locationId", Long.toString(WireValues.id(locationId)));
        var start = date(from);
        var end = date(to);
        if (start != null && end != null && !start.isBefore(end)) throw new IllegalArgumentException("时间范围无效");
        if (start != null) filters.put("from", start.toString());
        if (end != null) filters.put("to", end.toString());
        action = new Action("POSTS", filters);
    }

    @Tool(description = "学生查询本人已确认工时，月份 YYYY-MM，默认为本月。")
    public void myHours(@ToolParam(required = false) String month) {
        actor.requirePermission("STUDENT", "student.work-hours", "SELF");
        actor.requireQualification();
        action = new Action("MY_HOURS", monthFilter(month));
    }

    @Tool(description = "用工方查看本单位待审核工时，月份 YYYY-MM，可选。")
    public void unitHours(@ToolParam(required = false) String month) {
        actor.requirePermission("EMPLOYER", "employer.work-hours", "OWN_UNIT");
        actor.requireQualification();
        if (actor.unitId() == null) throw new IllegalArgumentException("缺少单位范围");
        action = new Action("UNIT_HOURS", monthFilter(month));
    }

    private static Map<String,String> monthFilter(String value) {
        if (value == null || value.isBlank()) return Map.of();
        return Map.of("month", BusinessRulesService.parseMonth(value).toString());
    }

    private static OffsetDateTime date(String value) {
        return value == null || value.isBlank() ? null : OffsetDateTime.parse(value);
    }

    private static void put(Map<String,String> fields, String field, String value, int length) {
        if (value == null || value.isBlank()) return;
        if (value.length() > length || !value.equals(ChatRecords.mask(value))) throw new IllegalArgumentException();
        fields.put(field, value.strip());
    }
}
