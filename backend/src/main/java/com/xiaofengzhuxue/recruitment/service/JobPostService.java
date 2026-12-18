package com.xiaofengzhuxue.recruitment.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.xiaofengzhuxue.audit.service.OperationAudit;
import com.xiaofengzhuxue.common.api.ApiException;
import com.xiaofengzhuxue.common.api.PageResponse;
import com.xiaofengzhuxue.common.api.WireValues;
import com.xiaofengzhuxue.identity.service.SessionPrincipal;
import com.xiaofengzhuxue.notice.mapper.NoticeMapper;
import com.xiaofengzhuxue.recruitment.dto.RecruitmentDto;
import com.xiaofengzhuxue.recruitment.dto.LocationDto;
import com.xiaofengzhuxue.recruitment.dto.RecruitmentQuery;
import com.xiaofengzhuxue.recruitment.entity.RecruitmentRows.Post;
import com.xiaofengzhuxue.recruitment.entity.RecruitmentRows.Shift;
import com.xiaofengzhuxue.recruitment.entity.RecruitmentRows.Terms;
import com.xiaofengzhuxue.recruitment.mapper.LocationMapper;
import com.xiaofengzhuxue.recruitment.mapper.RecruitmentMapper;
import com.xiaofengzhuxue.recruitment.mapper.RecruitmentMapper.PublicPostRow;
import com.xiaofengzhuxue.rules.service.BusinessRulesService;
import jakarta.validation.Validator;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class JobPostService {
    private static final String EMPLOYER_PERMISSION = "employer.recruitment";

    private final RecruitmentMapper mapper;
    private final LocationMapper locations;
    private final OperationAudit audit;
    private final NoticeMapper notices;
    private final Clock clock;
    private final ObjectMapper json;
    private final Validator validator;

    public JobPostService(RecruitmentMapper mapper, LocationMapper locations, OperationAudit audit,
                          NoticeMapper notices, Clock clock, ObjectMapper json, Validator validator) {
        this.mapper = mapper;
        this.locations = locations;
        this.audit = audit;
        this.notices = notices;
        this.clock = clock;
        this.json = json;
        this.validator = validator;
    }

    @Transactional(readOnly = true)
    public PageResponse<RecruitmentDto.PublicPost> publicList(RecruitmentQuery query) {
        var from = WireValues.utc(query.getFrom());
        var to = WireValues.utc(query.getTo());
        validateRange(from, to);
        Long category = optionalId(query.getCategoryId());
        Long location = optionalId(query.getLocationId());
        String keyword = LocationService.keyword(query.getKeyword());
        String postNo = optionalText(query.getPostNo());
        var now = now();
        var posts = mapper.publicPosts(keyword, postNo, category, location, from, to, now,
                query.getPageSize(), query.offset());
        var rows = publicViews(posts, from, to, now);
        return new PageResponse<>(rows, query.getPage(), query.getPageSize(),
                mapper.countPublicPosts(keyword, postNo, category, location, from, to, now));
    }

    @Transactional(readOnly = true)
    public RecruitmentDto.PublicPost publicDetail(String id) {
        var post = required(mapper.publicPost(WireValues.id(id)));
        return publicViews(List.of(post), null, null, now()).getFirst();
    }

    @Transactional(readOnly = true)
    public List<LocationDto.Location> publicLocations() {
        return mapper.publicLocations(now());
    }

    @Transactional(readOnly = true)
    public PageResponse<RecruitmentDto.Post> list(SessionPrincipal actor, RecruitmentQuery query) {
        long unitId = RecruitmentAccess.employer(actor, EMPLOYER_PERMISSION);
        String status = optionalText(query.getStatus());
        String keyword = LocationService.keyword(query.getKeyword());
        var rows = mapper.employerPosts(unitId, status, keyword, query.getPageSize(), query.offset()).stream()
                .map(this::employerView).toList();
        return new PageResponse<>(rows, query.getPage(), query.getPageSize(), mapper.countEmployerPosts(unitId, status, keyword));
    }

    @Transactional(readOnly = true)
    public RecruitmentDto.Post detail(SessionPrincipal actor, String id) {
        return employerView(required(mapper.employerPost(WireValues.id(id), RecruitmentAccess.employer(actor, EMPLOYER_PERMISSION))));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public RecruitmentDto.Post create(SessionPrincipal actor, RecruitmentDto.PostInput input) {
        long unitId = RecruitmentAccess.employer(actor, EMPLOYER_PERMISSION);
        lockUnit(unitId);
        long categoryId = category(input.categoryId());
        String postNo = "P" + UUID.randomUUID().toString().replace("-", "").substring(0, 12).toUpperCase(java.util.Locale.ROOT);
        mapper.createPost(unitId, postNo, input.title().strip(), categoryId, input.description().strip(), optionalText(input.eligibility()));
        long postId = mapper.lastInsertId();
        addDraft(postId, 1, "INITIAL", input);
        audit.success(actor, "POST_CREATE", "POST", postId);
        return employerView(required(mapper.employerPost(postId, unitId)));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public RecruitmentDto.Post update(SessionPrincipal actor, String id, JsonNode changes) {
        long unitId = RecruitmentAccess.employer(actor, EMPLOYER_PERMISSION);
        var post = lockPost(WireValues.id(id), unitId);
        var latest = required(mapper.latestTerms(post.id()));
        if ("PENDING".equals(latest.status())) throw ApiException.conflict("岗位当前有一条待审申请");
        var original = input(post, latest);
        var updated = merge(original, changes);
        long categoryId = updated.categoryId().equals(original.categoryId()) ? post.categoryId() : category(updated.categoryId());
        mapper.updatePost(post.id(), unitId, updated.title().strip(), categoryId, updated.description().strip(),
                optionalText(updated.eligibility()));
        if (!original.locationId().equals(updated.locationId()) || !original.hourlyRate().equals(updated.hourlyRate())
                || !Objects.equals(original.subsidy(), updated.subsidy())) {
            addDraft(post.id(), latest.revisionNo() + 1, post.activeTermsId() == null ? "INITIAL" : "CHANGE", updated);
        }
        audit.success(actor, "POST_UPDATE", "POST", post.id());
        return employerView(required(mapper.employerPost(post.id(), unitId)));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public RecruitmentDto.Review submit(SessionPrincipal actor, String id) {
        long unitId = RecruitmentAccess.employer(actor, EMPLOYER_PERMISSION);
        var post = lockPost(WireValues.id(id), unitId);
        var latest = required(mapper.latestTerms(post.id()));
        if ("PENDING".equals(latest.status())) return reviewView(latest);
        if ("APPROVED".equals(latest.status())) throw ApiException.conflict("当前岗位没有需要送审的条件变更");
        var now = now();
        if (post.activeTermsId() == null && mapper.visibleShifts(post.id(), null, null, now, unitId, "OPEN").isEmpty()) {
            throw ApiException.conflict("首次送审前请添加待发布班次");
        }
        if ("RETURNED".equals(latest.status())) {
            addDraft(post.id(), latest.revisionNo() + 1, latest.reviewType(), input(post, latest));
            latest = required(mapper.latestTerms(post.id()));
        }
        category(Long.toString(post.categoryId()));
        var location = required(locations.find(latest.locationId()));
        if (!"ACTIVE".equals(location.status())) throw ApiException.invalid("locationId", "请选择启用的地点");
        if (mapper.submitTerms(latest.id(), actor.accountId(), now, snapshot(input(post, latest))) != 1) {
            throw ApiException.conflict("岗位送审状态已变更");
        }
        if (post.activeTermsId() == null) mapper.status(post.id(), unitId, "PENDING_REVIEW");
        audit.success(actor, "POST_SUBMIT", "POST", post.id());
        return reviewView(required(mapper.terms(latest.id())));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public RecruitmentDto.Post publication(SessionPrincipal actor, String id, boolean publish) {
        long unitId = RecruitmentAccess.employer(actor, EMPLOYER_PERMISSION);
        var post = lockPost(WireValues.id(id), unitId);
        String expected = publish ? "UNPUBLISHED" : "PUBLISHED";
        String target = publish ? "PUBLISHED" : "UNPUBLISHED";
        if (target.equals(post.status())) return employerView(post);
        if (!expected.equals(post.status()) || post.activeTermsId() == null) throw ApiException.conflict("岗位状态不支持该操作");
        mapper.status(post.id(), unitId, target);
        if (!publish) {
            mapper.closePostInvitations(post.id());
            mapper.closePostApplications(post.id());
        }
        audit.success(actor, publish ? "POST_REPUBLISH" : "POST_UNPUBLISH", "POST", post.id());
        return employerView(required(mapper.employerPost(post.id(), unitId)));
    }

    @Transactional(readOnly = true)
    public PageResponse<RecruitmentDto.Review> reviews(SessionPrincipal actor, RecruitmentQuery query) {
        RecruitmentAccess.center(actor, "center.recruitment");
        Long unitId = optionalId(query.getUnitId());
        String status = optionalText(query.getStatus());
        var items = mapper.reviews(unitId, status, query.getPageSize(), query.offset()).stream().map(this::reviewView).toList();
        return new PageResponse<>(items, query.getPage(), query.getPageSize(), mapper.countReviews(unitId, status));
    }

    @Transactional(readOnly = true)
    public RecruitmentDto.Review review(SessionPrincipal actor, String id) {
        RecruitmentAccess.center(actor, "center.recruitment");
        return reviewView(required(mapper.terms(WireValues.id(id))));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public RecruitmentDto.Review decide(SessionPrincipal actor, String id, RecruitmentDto.ReviewInput request) {
        RecruitmentAccess.center(actor, "center.recruitment");
        var candidate = required(mapper.terms(WireValues.id(id)));
        long unitId = required(mapper.unitForPost(candidate.postId()));
        var post = lockPost(candidate.postId(), unitId);
        var terms = required(mapper.terms(candidate.id()));
        boolean approve = "APPROVE".equals(request.decision());
        String reason = optionalText(request.reason());
        if (approve && request.hardshipPriority() == null) throw ApiException.invalid("hardshipPriority", "请选择是否执行困难学生优先");
        if (!approve && reason == null) throw ApiException.invalid("reason", "请填写退回原因");
        var now = now();
        String status = approve ? "APPROVED" : "RETURNED";
        if (mapper.decide(terms.id(), status, actor.accountId(), now, reason, Boolean.TRUE.equals(request.hardshipPriority())) != 1) {
            throw ApiException.conflict("该送审申请已处理");
        }
        if (approve) mapper.activate(post.id(), unitId, terms.id(), now);
        else if (post.activeTermsId() == null) mapper.status(post.id(), unitId, "RETURNED");
        for (long recipient : mapper.activeUnitMembers(unitId)) {
            notices.send(recipient, "post-review:" + terms.id(), "POST_REVIEW_RESULT", "岗位审核结果",
                    approve ? "岗位审核已通过" : "岗位申请已退回，可查看审核意见", "POST", post.id());
        }
        audit.success(actor, "POST_REVIEW", "POST", post.id());
        return reviewView(required(mapper.terms(terms.id())));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public List<RecruitmentDto.Shift> addShifts(SessionPrincipal actor, String id, RecruitmentDto.ShiftBatch batch) {
        long unitId = RecruitmentAccess.employer(actor, EMPLOYER_PERMISSION);
        var post = lockPost(WireValues.id(id), unitId);
        if ("PENDING_REVIEW".equals(post.status())) throw ApiException.conflict("岗位正在审核");
        var now = now();
        for (var request : batch.shifts()) {
            var start = WireValues.utc(request.startAt());
            var end = WireValues.utc(request.endAt());
            var deadline = WireValues.utc(request.applicationDeadlineAt());
            if (!end.isAfter(start) || deadline.isAfter(start) || !deadline.isAfter(now)) {
                throw ApiException.invalid("shifts", "报名截止须在当前时间之后且不得晚于开班，班次结束须晚于开始");
            }
        }
        var result = new ArrayList<RecruitmentDto.Shift>();
        for (var request : batch.shifts()) {
            mapper.addShift(post.id(), WireValues.utc(request.startAt()), WireValues.utc(request.endAt()),
                    request.capacity(), WireValues.utc(request.applicationDeadlineAt()));
            result.add(shiftView(required(mapper.shift(mapper.lastInsertId(), post.id())), post.status(), now));
        }
        audit.success(actor, "SHIFT_BATCH_CREATE", "POST", post.id());
        return result;
    }

    @Transactional(readOnly = true)
    public PageResponse<RecruitmentDto.Shift> shifts(SessionPrincipal actor, RecruitmentQuery query) {
        long unitId = RecruitmentAccess.employer(actor, EMPLOYER_PERMISSION);
        Long postId = optionalId(query.getPostId());
        var from = WireValues.utc(query.getFrom());
        var to = WireValues.utc(query.getTo());
        validateRange(from, to);
        var now = now();
        String status = optionalText(query.getStatus());
        var rows = mapper.employerShifts(unitId, postId, from, to, status, now, query.getPageSize(), query.offset()).stream()
                .map(shift -> shiftView(shift, required(mapper.employerPost(shift.postId(), unitId)).status(), now)).toList();
        return new PageResponse<>(rows, query.getPage(), query.getPageSize(),
                mapper.countEmployerShifts(unitId, postId, from, to, status, now));
    }

    public Post lockPost(long postId, long unitId) {
        lockUnit(unitId);
        if (mapper.lockPost(postId, unitId) == null) throw ApiException.notFound();
        return required(mapper.employerPost(postId, unitId));
    }

    public void lockUnit(long unitId) {
        if (mapper.lockApprovedUnit(unitId) == null) throw ApiException.notFound();
    }

    public LocalDateTime now() {
        return LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC).truncatedTo(ChronoUnit.MILLIS);
    }

    public static RecruitmentDto.Shift shiftView(Shift row, String postStatus, LocalDateTime now) {
        String status = "CANCELLED".equals(row.status()) ? "CANCELLED"
                : now.isBefore(row.endAt()) ? "OPEN" : "ENDED";
        int remaining = Math.max(0, row.capacity() - row.occupied());
        String admission = "PUBLISHED".equals(postStatus) && "OPEN".equals(status) && now.isBefore(row.applyDeadlineAt())
                ? remaining > 0 ? "APPLY" : "WAITLIST" : "CLOSED";
        return new RecruitmentDto.Shift(Long.toString(row.id()), Long.toString(row.postId()),
                WireValues.responseTime(row.startAt()), WireValues.responseTime(row.endAt()),
                WireValues.responseTime(row.applyDeadlineAt()), row.capacity(), remaining, status, admission, row.cancelReason());
    }

    public static RecruitmentDto.Subsidy subsidy(Terms terms) {
        return subsidy(terms.subsidyAmount(), terms.subsidyRule(), terms.subsidyMinMinutes());
    }

    private static RecruitmentDto.Subsidy subsidy(BigDecimal amount, String rule, Integer minMinutes) {
        return rule == null ? null : new RecruitmentDto.Subsidy(amount.toPlainString(), rule, minMinutes);
    }

    private List<RecruitmentDto.PublicPost> publicViews(List<PublicPostRow> posts, LocalDateTime from,
                                                       LocalDateTime to, LocalDateTime now) {
        if (posts.isEmpty()) return List.of();
        var ids = posts.stream().map(PublicPostRow::id).toList();
        var shifts = mapper.publicShifts(ids, from, to, now).stream().collect(Collectors.groupingBy(Shift::postId));
        return posts.stream().map(post -> publicView(post, shifts.getOrDefault(post.id(), List.of()), now)).toList();
    }

    private static RecruitmentDto.PublicPost publicView(PublicPostRow post, List<Shift> rows, LocalDateTime now) {
        var location = new LocationDto.Location(Long.toString(post.locationId()), post.name(), post.address());
        var shifts = rows.stream()
                .map(row -> shiftView(row, post.status(), now)).toList();
        return new RecruitmentDto.PublicPost(Long.toString(post.id()), post.postNo(), post.title(),
                Long.toString(post.categoryId()), post.description(), post.requirements(), post.unitName(),
                location, post.hourlyRate().toPlainString(),
                subsidy(post.subsidyAmount(), post.subsidyRule(), post.subsidyMinMinutes()), post.hardshipPriority(), shifts);
    }

    private RecruitmentDto.Post employerView(Post post) {
        var latest = required(mapper.latestTerms(post.id()));
        var approved = post.activeTermsId() == null ? null : required(mapper.terms(post.activeTermsId()));
        return new RecruitmentDto.Post(Long.toString(post.id()), post.postNo(), Long.toString(post.unitId()),
                post.status(), input(post, latest), approved == null ? null : new RecruitmentDto.Terms(
                approved.revisionNo(), Long.toString(approved.locationId()), approved.hourlyRate().toPlainString(), subsidy(approved)),
                latest.submittedAt() == null ? null : Long.toString(latest.id()), approved != null && approved.hardshipPriority());
    }

    private RecruitmentDto.Review reviewView(Terms terms) {
        if (terms.submittedAt() == null) throw ApiException.notFound();
        long unitId = required(mapper.unitForPost(terms.postId()));
        try {
            var proposed = json.readValue(terms.proposalSnapshotJson(), RecruitmentDto.PostInput.class);
            return new RecruitmentDto.Review(Long.toString(terms.id()), Long.toString(terms.postId()),
                    Long.toString(unitId), "INITIAL".equals(terms.reviewType()) ? "INITIAL" : "TERMS_CHANGE",
                    proposed, terms.status(), terms.reviewNote(), "APPROVED".equals(terms.status()) ? terms.hardshipPriority() : null,
                    WireValues.responseTime(terms.submittedAt()), WireValues.responseTime(terms.reviewedAt()));
        } catch (JsonProcessingException error) {
            throw new IllegalStateException("送审快照无法读取", error);
        }
    }

    private static RecruitmentDto.PostInput input(Post post, Terms terms) {
        return new RecruitmentDto.PostInput(post.title(), Long.toString(post.categoryId()), post.description(),
                post.requirements(), Long.toString(terms.locationId()), terms.hourlyRate().toPlainString(), subsidy(terms));
    }

    private void addDraft(long postId, int revision, String type, RecruitmentDto.PostInput input) {
        var location = locations.find(WireValues.id(input.locationId()));
        if (location == null || !"ACTIVE".equals(location.status())) throw ApiException.invalid("locationId", "请选择启用的地点");
        BigDecimal rate = BusinessRulesService.money(input.hourlyRate());
        var subsidy = input.subsidy();
        BigDecimal amount = BigDecimal.ZERO.setScale(2);
        if (subsidy != null) {
            if (!subsidy.amount().matches("[0-9]{1,10}\\.[0-9]{2}"))
                throw ApiException.invalid("subsidy.amount", "补贴金额须有两位小数");
            amount = new BigDecimal(subsidy.amount());
            if (amount.signum() <= 0) throw ApiException.invalid("subsidy.amount", "补贴金额须大于零");
            if ("MIN_APPROVED_MINUTES".equals(subsidy.condition()) != (subsidy.thresholdMinutes() != null))
                throw ApiException.invalid("subsidy.thresholdMinutes", "只有指定分钟数条件需要填写阈值");
        }
        mapper.addTerms(postId, revision, type, location.versionId(), mapper.currentRate(rate), rate, amount,
                subsidy == null ? null : subsidy.condition(), subsidy == null ? null : subsidy.thresholdMinutes());
    }

    private long category(String value) {
        Long category = mapper.activeCategory(WireValues.id(value));
        if (category == null) throw ApiException.invalid("categoryId", "请选择启用的岗位类别");
        return category;
    }

    private RecruitmentDto.PostInput merge(RecruitmentDto.PostInput current, JsonNode changes) {
        if (changes == null || !changes.isObject() || changes.isEmpty()) throw ApiException.invalid("body", "请填写要修改的字段");
        ObjectNode node = json.valueToTree(current);
        changes.fields().forEachRemaining(field -> {
            if (!node.has(field.getKey()) || (field.getValue().isNull() && !"subsidy".equals(field.getKey()))) {
                throw ApiException.invalid(field.getKey(), "字段不存在或值无效");
            }
            node.set(field.getKey(), field.getValue());
        });
        try {
            var result = json.treeToValue(node, RecruitmentDto.PostInput.class);
            var issues = validator.validate(result).stream()
                    .map(issue -> new ApiException.FieldIssue(issue.getPropertyPath().toString(), issue.getMessage())).toList();
            if (!issues.isEmpty()) throw ApiException.invalid(issues);
            return result;
        } catch (JsonProcessingException error) {
            throw ApiException.invalid("body", "岗位资料格式无效");
        }
    }

    private String snapshot(RecruitmentDto.PostInput input) {
        try {
            return json.writeValueAsString(input);
        } catch (JsonProcessingException error) {
            throw new IllegalStateException("岗位送审快照无法保存", error);
        }
    }

    static <T> T required(T value) {
        if (value == null) throw ApiException.notFound();
        return value;
    }

    static Long optionalId(String value) {
        return value == null || value.isBlank() ? null : WireValues.id(value);
    }

    static String optionalText(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    static void validateRange(LocalDateTime from, LocalDateTime to) {
        if (from != null && to != null && !from.isBefore(to)) throw ApiException.invalid("to", "结束时间须晚于开始时间");
    }
}
