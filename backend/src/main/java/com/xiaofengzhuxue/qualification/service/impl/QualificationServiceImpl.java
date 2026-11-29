package com.xiaofengzhuxue.qualification.service.impl;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.xiaofengzhuxue.audit.service.OperationAudit;
import com.xiaofengzhuxue.common.api.ApiException;
import com.xiaofengzhuxue.common.api.PageResponse;
import com.xiaofengzhuxue.common.api.WireValues;
import com.xiaofengzhuxue.identity.mapper.AccountMapper;
import com.xiaofengzhuxue.identity.service.AccountService;
import com.xiaofengzhuxue.identity.service.SessionPrincipal;
import com.xiaofengzhuxue.notice.mapper.NoticeMapper;
import com.xiaofengzhuxue.qualification.dto.QualificationQuery;
import com.xiaofengzhuxue.qualification.dto.QualificationRequest;
import com.xiaofengzhuxue.qualification.dto.QualificationResponse;
import com.xiaofengzhuxue.qualification.entity.ProofFile;
import com.xiaofengzhuxue.qualification.entity.QualificationApplication;
import com.xiaofengzhuxue.qualification.mapper.QualificationMapper;
import com.xiaofengzhuxue.qualification.service.ProofStorage;
import com.xiaofengzhuxue.qualification.service.QualificationService;
import jakarta.validation.Validator;
import java.util.ArrayList;
import java.util.List;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

@Service
public class QualificationServiceImpl implements QualificationService {
    private static final String STUDENT = "STUDENT";
    private static final String EMPLOYER = "EMPLOYER";
    private static final String PENDING = "PENDING";
    private static final String APPROVED = "APPROVED";
    private static final String RETURNED = "RETURNED";

    private final QualificationMapper mapper;
    private final AccountMapper accounts;
    private final PasswordEncoder encoder;
    private final ProofStorage storage;
    private final OperationAudit audit;
    private final NoticeMapper notices;
    private final ObjectMapper json;
    private final Validator validator;

    public QualificationServiceImpl(QualificationMapper mapper, AccountMapper accounts, PasswordEncoder encoder,
                                    ProofStorage storage, OperationAudit audit, NoticeMapper notices,
                                    ObjectMapper json, Validator validator) {
        this.mapper = mapper;
        this.accounts = accounts;
        this.encoder = encoder;
        this.storage = storage;
        this.audit = audit;
        this.notices = notices;
        this.json = json;
        this.validator = validator;
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public QualificationResponse registerStudent(QualificationRequest.StudentRegistration request) {
        long college = college(request.collegeId());
        long userId = createAccount(request.username(), request.password(), request.fullName().strip(), STUDENT);
        mapper.createStudent(userId, request.fullName().strip());
        long studentId = mapper.lastInsertId();
        mapper.submitStudent(studentId, 1, request.fullName().strip(), request.studentNo().strip(), college);
        var application = require(mapper.latest(STUDENT, studentId));
        audit.registration(userId, STUDENT, null, application.id());
        return response(application, false);
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public QualificationResponse registerEmployer(QualificationRequest.EmployerRegistration request, MultipartFile proof) {
        long unitTypeId = unitType(request.unitTypeCode());
        long userId = createAccount(request.username(), request.password(), request.contactName().strip(), EMPLOYER);
        Long proofId = employerProof(request.unitTypeCode(), proof, null, userId);
        mapper.createUnit(request.unitName().strip(), unitTypeId, request.contactName().strip(), request.contactPhone().strip());
        long unitId = mapper.lastInsertId();
        mapper.addUnitMember(unitId, userId);
        mapper.submitUnit(unitId, 1, request.unitName().strip(), unitTypeId, request.contactName().strip(),
                request.contactPhone().strip(), proofId, userId);
        var application = require(mapper.latest(EMPLOYER, unitId));
        audit.registration(userId, EMPLOYER, unitId, application.id());
        return response(application, false);
    }

    @Override
    @Transactional(readOnly = true)
    public QualificationResponse current(SessionPrincipal actor) {
        var subject = subjectOf(actor);
        return response(require(mapper.latest(subject.type(), subject.id())), false);
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public QualificationResponse resubmit(SessionPrincipal actor, JsonNode form, MultipartFile proof) {
        var subject = subjectOf(actor);
        lock(subject);
        var previous = require(mapper.latest(subject.type(), subject.id()));
        try {
            if (!RETURNED.equals(previous.status()) || previous.userId() != actor.accountId()) {
                throw ApiException.conflict("只有被退回的申请可以补交");
            }
            if (STUDENT.equals(subject.type())) {
                if (proof != null) {
                    throw ApiException.invalid("proof", "在校认证不接收经营证明");
                }
                var student = readForm(form, QualificationRequest.StudentForm.class);
                mapper.submitStudent(subject.id(), previous.revisionNo() + 1, student.fullName().strip(),
                        student.studentNo().strip(), college(student.collegeId()));
                mapper.studentStatus(subject.id(), PENDING);
            } else {
                var employer = readForm(form, QualificationRequest.EmployerForm.class);
                long typeId = unitType(employer.unitTypeCode());
                Long proofId = employerProof(employer.unitTypeCode(), proof, previous.proofId(), actor.accountId());
                mapper.submitUnit(subject.id(), previous.revisionNo() + 1, employer.unitName().strip(), typeId,
                        employer.contactName().strip(), employer.contactPhone().strip(), proofId, actor.accountId());
                mapper.unitStatus(subject.id(), PENDING);
            }
            var application = require(mapper.latest(subject.type(), subject.id()));
            audit.success(actor, "RESUBMIT_QUALIFICATION", subject.type(), application.id());
            return response(application, false);
        } catch (RuntimeException failure) {
            audit.failureOnRollback(actor, "RESUBMIT_QUALIFICATION", subject.type(), previous.id(), failure);
            throw failure;
        }
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<QualificationResponse> list(SessionPrincipal actor, QualificationQuery query) {
        center(actor);
        long total = mapper.count(query.getType(), query.getStatus());
        var rows = mapper.list(query.getType(), query.getStatus(), query.getPageSize(), query.offset()).stream()
                .map(row -> response(row, false)).toList();
        return new PageResponse<>(rows, query.getPage(), query.getPageSize(), total);
    }

    @Override
    @Transactional(readOnly = true)
    public QualificationResponse detail(SessionPrincipal actor, String applicationId) {
        center(actor);
        return response(application(applicationId), true);
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public QualificationResponse updateHardship(SessionPrincipal actor, String applicationId, boolean recognized) {
        center(actor);
        var selected = application(applicationId);
        if (!STUDENT.equals(selected.type())) throw ApiException.notFound();
        lock(new Subject(STUDENT, selected.subjectId()));
        var latest = require(mapper.latest(STUDENT, selected.subjectId()));
        if (latest.id() != selected.id() || !APPROVED.equals(latest.status())) {
            throw ApiException.conflict("仅可更新当前已通过的学生认证认定");
        }
        mapper.hardshipUpdate(latest.subjectId(), recognized);
        audit.success(actor, "STUDENT_HARDSHIP_UPDATE", "STUDENT_VERIFICATION", latest.id());
        return response(latest, true);
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public QualificationResponse review(SessionPrincipal actor, String applicationId, QualificationRequest.Decision decision) {
        center(actor);
        var candidate = application(applicationId);
        var subject = new Subject(candidate.type(), candidate.subjectId());
        lock(subject);
        var row = require(mapper.find(candidate.type(), candidate.id()));
        try {
            boolean approve = "APPROVE".equals(decision.decision());
            String reason = decision.reason() == null || decision.reason().isBlank() ? null : decision.reason().strip();
            if (!approve && reason == null) {
                throw ApiException.invalid("reason", "请填写退回原因");
            }
            String status = approve ? APPROVED : RETURNED;
            applyDecision(actor, row, status, reason);
            notices.send(row.userId(), "qualification:" + applicationId, "QUALIFICATION_RESULT",
                    "资格审核结果", approve ? "资格审核已通过" : "资格申请已退回，请查看原因后补交",
                    row.type() + "_VERIFICATION", row.id());
            audit.success(actor, "REVIEW_QUALIFICATION", row.type(), row.id());
            return response(require(mapper.find(row.type(), row.id())), true);
        } catch (RuntimeException failure) {
            audit.failureOnRollback(actor, "REVIEW_QUALIFICATION", row.type(), row.id(), failure);
            throw failure;
        }
    }

    private void applyDecision(SessionPrincipal actor, QualificationApplication row, String status, String reason) {
        boolean approved = APPROVED.equals(status);
        if (STUDENT.equals(row.type())) {
            if (mapper.reviewStudent(row.id(), status, actor.accountId(), reason) != 1) {
                throw ApiException.conflict("该申请已处理");
            }
            if (approved) {
                try {
                    mapper.approveStudent(row.subjectId(), row.submittedName(), row.submittedStudentNo(), row.submittedCollegeId());
                } catch (DuplicateKeyException duplicate) {
                    throw ApiException.duplicate("该学号已有获批的在校认证");
                }
                mapper.displayName(row.userId(), row.submittedName());
            } else {
                mapper.studentStatus(row.subjectId(), status);
            }
        } else {
            if (mapper.reviewUnit(row.id(), status, actor.accountId(), reason) != 1) {
                throw ApiException.conflict("该申请已处理");
            }
            if (approved) {
                mapper.approveUnit(row.subjectId(), row.submittedName(), row.unitTypeId(), row.contactName(), row.contactPhone());
                mapper.displayName(row.userId(), row.contactName());
            } else {
                mapper.unitStatus(row.subjectId(), status);
            }
        }
    }

    @Override
    @Transactional(readOnly = true)
    public ProofFile proof(SessionPrincipal actor, String applicationId) {
        boolean reviewer = actor.roles().contains("CENTER");
        if (reviewer) {
            center(actor);
        } else {
            actor.requirePermission(EMPLOYER, "employer.qualification", "OWN_UNIT");
        }
        var row = application(applicationId);
        if (row.proofId() == null || !EMPLOYER.equals(row.type())
                || (!reviewer && (row.userId() != actor.accountId() || !Long.valueOf(row.subjectId()).equals(actor.unitId())))) {
            throw ApiException.notFound();
        }
        ProofFile proof = mapper.proof(row.proofId());
        if (proof == null) {
            throw ApiException.notFound();
        }
        return proof;
    }

    @Override
    public QualificationResponse.Profile profile(SessionPrincipal actor) {
        var student = actor.roles().contains(STUDENT) ? mapper.studentProfile(actor.accountId()) : null;
        return new QualificationResponse.Profile(Long.toString(actor.accountId()), actor.displayName(),
                student == null ? null : student.studentNo(),
                student == null || student.collegeId() == null ? null : student.collegeId().toString(),
                student == null ? null : student.contact());
    }

    @Override
    @Transactional
    public QualificationResponse.Profile updateContact(SessionPrincipal actor, QualificationRequest.Contact request) {
        actor.requirePermission(STUDENT, "student.qualification", "SELF");
        String contact = request.contactPhone().strip();
        if (mapper.updateContact(actor.accountId(), contact.isEmpty() ? null : contact) != 1) {
            throw ApiException.notFound();
        }
        audit.success(actor, "UPDATE_CONTACT", "ACCOUNT", actor.accountId());
        return profile(actor);
    }

    private long createAccount(String rawUsername, String password, String displayName, String role) {
        String username = AccountService.normalize(rawUsername);
        if (username.isBlank() || username.length() > 80) {
            throw ApiException.invalid("username", "账号格式无效");
        }
        if (!AccountService.passwordFitsBcrypt(password)) {
            throw ApiException.invalid("password", "密码不能超过 72 字节");
        }
        try {
            accounts.insertAccount(username, encoder.encode(password), displayName);
        } catch (DuplicateKeyException duplicate) {
            throw ApiException.duplicate("该账号已注册");
        }
        long id = mapper.lastInsertId();
        if (accounts.grantRole(id, role) != 1) {
            throw new IllegalStateException("缺少可用的注册角色 " + role);
        }
        return id;
    }

    private Long employerProof(String type, MultipartFile proof, Long previousProof, long actor) {
        if (!"CAMPUS_MERCHANT".equals(type)) {
            if (proof != null) {
                throw ApiException.invalid("proof", "校内商户才需要提交经营证明");
            }
            return null;
        }
        if (proof != null) {
            return storage.store(proof, actor);
        }
        if (previousProof != null && mapper.proof(previousProof) != null) {
            storage.resource(mapper.proof(previousProof));
            return previousProof;
        }
        throw ApiException.invalid("proof", "请上传校内经营证明");
    }

    private long college(String id) {
        Long college;
        try {
            college = mapper.activeCollege(WireValues.id(id));
        } catch (ApiException error) {
            throw ApiException.invalid("collegeId", "请选择有效的学院");
        }
        if (college == null) {
            throw ApiException.invalid("collegeId", "请选择启用的学院");
        }
        return college;
    }

    private long unitType(String code) {
        if (!List.of("SCHOOL_DEPARTMENT", "CAMPUS_MERCHANT").contains(code)) {
            throw ApiException.invalid("unitTypeCode", "请选择有效的用工单位类型");
        }
        Long type = mapper.activeUnitType(code);
        if (type == null) {
            throw ApiException.invalid("unitTypeCode", "请选择启用的用工单位类型");
        }
        return type;
    }

    private Subject subjectOf(SessionPrincipal actor) {
        if (actor.roles().contains(STUDENT)) {
            actor.requirePermission(STUDENT, "student.qualification", "SELF");
            Long id = mapper.studentId(actor.accountId());
            if (id != null) {
                return new Subject(STUDENT, id);
            }
        } else if (actor.roles().contains(EMPLOYER)) {
            actor.requirePermission(EMPLOYER, "employer.qualification", "OWN_UNIT");
            if (actor.unitId() != null) {
                return new Subject(EMPLOYER, actor.unitId());
            }
        }
        throw ApiException.forbidden();
    }

    private void lock(Subject subject) {
        Long locked = STUDENT.equals(subject.type()) ? mapper.lockStudent(subject.id()) : mapper.lockUnit(subject.id());
        if (locked == null) {
            throw ApiException.notFound();
        }
    }

    private QualificationApplication application(String key) {
        String type;
        if (key.startsWith("S-")) {
            type = STUDENT;
        } else if (key.startsWith("E-")) {
            type = EMPLOYER;
        } else {
            throw ApiException.notFound();
        }
        return require(mapper.find(type, WireValues.id(key.substring(2))));
    }

    private static QualificationApplication require(QualificationApplication application) {
        if (application == null) {
            throw ApiException.notFound();
        }
        return application;
    }

    private static void center(SessionPrincipal actor) {
        actor.requirePermission("CENTER", "center.qualification", "CAMPUS");
    }

    private <T> T readForm(JsonNode form, Class<T> type) {
        try {
            if (!form.isObject()) {
                throw ApiException.invalid("form", "请提交资格资料");
            }
            T parsed = json.treeToValue(form, type);
            var issues = validator.validate(parsed).stream()
                    .map(error -> new ApiException.FieldIssue(error.getPropertyPath().toString(), error.getMessage()))
                    .toList();
            if (!issues.isEmpty()) {
                throw ApiException.invalid(issues);
            }
            return parsed;
        } catch (JsonProcessingException error) {
            throw ApiException.invalid("form", "资格资料格式无效");
        }
    }

    private QualificationResponse response(QualificationApplication row, boolean showReviewer) {
        boolean student = STUDENT.equals(row.type());
        var history = new ArrayList<QualificationResponse.History>();
        for (var revision : mapper.history(row.type(), row.subjectId(), row.revisionNo())) {
            history.add(new QualificationResponse.History(PENDING, WireValues.responseTime(revision.submittedAt()), null));
            if (revision.reviewedAt() != null) {
                history.add(new QualificationResponse.History(revision.status(),
                        WireValues.responseTime(revision.reviewedAt()), revision.reviewNote()));
            }
        }
        return new QualificationResponse((student ? "S-" : "E-") + row.id(), row.type(), row.status(),
                WireValues.responseTime(row.submittedAt()), row.reviewNote(),
                student ? new QualificationResponse.Student(row.submittedName(), row.submittedStudentNo(),
                        row.submittedCollegeId().toString(), mapper.collegeName(row.submittedCollegeId())) : null,
                student ? null : new QualificationResponse.Employer(row.submittedName(), row.unitTypeCode(),
                        row.contactName(), row.contactPhone(), row.proofId() != null),
                history, showReviewer && row.reviewedById() != null ? row.reviewedById().toString() : null,
                showReviewer && student && APPROVED.equals(row.status()) ? mapper.hardship(row.subjectId()) : null);
    }

    private record Subject(String type, long id) {}
}
