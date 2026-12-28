package com.xiaofengzhuxue.ai.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.xiaofengzhuxue.ai.dto.AiDto.*;
import com.xiaofengzhuxue.ai.mapper.ChatMapper;
import com.xiaofengzhuxue.common.api.*;
import com.xiaofengzhuxue.common.web.TraceFilter;
import com.xiaofengzhuxue.identity.service.SessionPrincipal;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ChatRecords {
    private static final Pattern PRIVATE = Pattern.compile(
            "(?i)[\\w.+-]+@[\\w.-]+|(?:姓名|学号|电话|账号|密码|身份证|联系方式)\\s*[:：是为]?\\s*[^，。\\s、？?]+|\\d{6,}|sk-[a-z0-9_-]+");
    // In registration questions “账号” is the object of the verb, not a credential label.
    private static final Pattern REGISTRATION = Pattern.compile(
            "(注册了?)账号(?=还?(?:没|未|没有)通过(?:在校)?(?:资格|身份|入驻)?(?:审核|认证))");
    private final ChatMapper mapper;
    private final Clock clock;
    private final ObjectMapper json;

    public ChatRecords(ChatMapper mapper, Clock clock, ObjectMapper json) {
        this.mapper = mapper;
        this.clock = clock;
        this.json = json;
    }

    record Turn(long id, long conversation, SessionPrincipal actor, String trace,
                String question, List<ChatMapper.Previous> history, long started) {}

    static String mask(String text) {
        return text == null ? null : PRIVATE.matcher(text).replaceAll("***");
    }

    @Transactional
    public Turn begin(SessionPrincipal actor, Question request, boolean rejected) {
        long conversation;
        if (request.conversationId() == null) {
            mapper.create(actor.accountId());
            conversation = mapper.inserted();
        } else {
            conversation = WireValues.id(request.conversationId());
            if (mapper.owned(conversation, actor.accountId()) == null) throw ApiException.notFound();
        }
        String question = rejected ? "已拦截越界请求" : maskQuestion(request.question());
        var history = mapper.history(conversation, actor.accountId());
        mapper.start(conversation, actor.accountId(), TraceFilter.traceId(), question);
        return new Turn(mapper.inserted(), conversation, actor, TraceFilter.traceId(), question, history, System.nanoTime());
    }

    static String maskQuestion(String raw) {
        return mask(REGISTRATION.matcher(raw.strip()).replaceAll("$1"));
    }

    @Transactional
    public void finish(Turn turn, String outcome, String text, Action action, AiChannels.Hits hits,
                       Set<String> cited, Integer first, int elapsed) {
        String encoded = null;
        if (action != null) {
            try { encoded = json.writeValueAsString(action); }
            catch (JsonProcessingException failure) { throw new IllegalStateException(failure); }
        }
        var build = hits == null ? null : hits.build();
        if (mapper.finish(turn.id(), turn.actor().accountId(), mask(text), encoded, outcome,
                build == null ? null : build.channelId(), build == null ? null : build.id(), first, elapsed,
                cited.isEmpty() ? "NONE" : "CITED") != 1) throw ApiException.conflict("回答已结束");
        if (hits != null) {
            int rank = 0;
            for (String id : hits.ids()) mapper.source(turn.id(), WireValues.id(id), ++rank, cited.contains(id));
        }
    }

    @Transactional
    public Vote feedback(SessionPrincipal actor, String answerId, Feedback input) {
        if (!actor.roles().contains("STUDENT") && !actor.roles().contains("EMPLOYER")) throw ApiException.forbidden();
        long id = WireValues.id(answerId);
        if (mapper.feedbackTarget(id, actor.accountId()) == null) throw ApiException.notFound();
        var now = LocalDateTime.now(clock.withZone(ZoneOffset.UTC)).truncatedTo(ChronoUnit.MILLIS);
        var comment = mask(input.comment());
        mapper.rate(id, actor.accountId(), input.rating(), comment, now);
        return new Vote(answerId, input.rating(), comment, WireValues.responseTime(now));
    }

    @Transactional(readOnly = true)
    public PageResponse<Log> logs(SessionPrincipal actor, PageQuery page, OffsetDateTime from,
                                  OffsetDateTime to, String outcome, Rating rating) {
        actor.requirePermission("CENTER", "center.knowledge", "CAMPUS");
        if (from != null && to != null && !to.isAfter(from)) throw ApiException.invalid("to", "结束时间须晚于开始时间");
        var filter = new ChatMapper.Filter(WireValues.utc(from), WireValues.utc(to), outcome, rating);
        var data = mapper.logs(filter, page.getPageSize(), page.offset()).stream().map(row ->
            new Log(Long.toString(row.id()), Long.toString(row.user()), row.question(), row.answer(),
                    row.chunks() == null ? List.of() : List.of(row.chunks().split(",")), row.outcome(),
                    row.first(), row.elapsed(), row.rating(), WireValues.responseTime(row.created()))).toList();
        return new PageResponse<>(data, page.getPage(), page.getPageSize(), mapper.count(filter));
    }
}
