package com.xiaofengzhuxue.ai.service;

import com.xiaofengzhuxue.ai.dto.AiDto.*;
import com.xiaofengzhuxue.ai.mapper.IndexMapper;
import com.xiaofengzhuxue.ai.mapper.IndexMapper.Build;
import com.xiaofengzhuxue.audit.service.OperationAudit;
import com.xiaofengzhuxue.common.api.ApiException;
import com.xiaofengzhuxue.common.api.WireValues;
import com.xiaofengzhuxue.identity.service.SessionPrincipal;
import com.xiaofengzhuxue.policy.entity.PolicyRows.TextChunk;
import com.xiaofengzhuxue.policy.mapper.PolicyMapper;
import jakarta.annotation.PreDestroy;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.SimpleVectorStore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class AiChannels {
    private static final Logger log = LoggerFactory.getLogger(AiChannels.class);
    private final AiModels models;
    private final IndexMapper index;
    private final PolicyMapper policies;
    private final OperationAudit audit;
    private final TransactionTemplate tx;
    private final Clock clock;
    private final Path files;
    private final ExecutorService worker = Executors.newSingleThreadExecutor(Thread.ofPlatform().name("policy-index").factory());

    public AiChannels(AiModels models, IndexMapper index, PolicyMapper policies, OperationAudit audit,
                      TransactionTemplate tx, Clock clock, @Value("${app.proof-directory}") String root) {
        this.models = models;
        this.index = index;
        this.policies = policies;
        this.audit = audit;
        this.tx = tx;
        this.clock = clock;
        this.files = Path.of(root).toAbsolutePath().normalize();
    }

    @EventListener(ApplicationReadyEvent.class)
    public void recover() {
        tx.executeWithoutResult(status -> {
            index.lock();
            for (long job : index.unfinished()) {
                index.fail(job, null, "重建中断，请重新提交");
                index.finish(job);
            }
        });
    }

    @PreDestroy
    public void shutdown() { worker.shutdownNow(); }

    public Settings settings() {
        var config = index.config();
        var digest = digest(corpus());
        var channels = Arrays.stream(Channel.values()).map(channel -> {
            boolean enabled = models.chat(channel) != null;
            String reason = enabled ? unavailable(index.active(channel), digest) : "通道未配置或未启用";
            return new Availability(channel, enabled, reason == null, reason);
        }).toList();
        return new Settings(config.enabled(), config.preferredChannel(), channels);
    }

    public Settings configure(SessionPrincipal actor, Config config) {
        actor.requireAdminPermission("ai.manage");
        tx.executeWithoutResult(status -> {
            index.configure(config.enabled(), config.preferredChannel(), actor.accountId());
            audit.success(actor, "AI_SETTINGS_UPDATE", "QA_CONFIG", 1L);
        });
        return settings();
    }

    public Job rebuild(SessionPrincipal actor, Rebuild input) {
        authorize(actor);
        if (new HashSet<>(input.channels()).size() != input.channels().size()) {
            throw ApiException.invalid("channels", "请勿重复选择通道");
        }
        long job = tx.execute(status -> {
            index.lock();
            if (index.running() != 0) throw ApiException.conflict("已有索引重建任务运行中");
            var rows = corpus();
            if (rows.isEmpty()) throw ApiException.conflict("请先发布含有条款的制度文件");
            byte[] hash = digest(rows);
            index.enqueue();
            long id = index.inserted();
            for (var channel : input.channels()) {
                index.createBuild(id, channel, models.embeddingName, models.dimension, hash);
            }
            audit.success(actor, "POLICY_INDEX_REBUILD", "KB_REBUILD_JOB", id);
            return id;
        });
        worker.execute(() -> run(job));
        return progress(actor, Long.toString(job));
    }

    public Job progress(SessionPrincipal actor, String key) {
        authorize(actor);
        var task = index.task(WireValues.id(key));
        if (task == null) throw ApiException.notFound();
        return new Job(key, task.status(), index.stages(task.id()), WireValues.responseTime(task.submitted()),
                WireValues.responseTime(task.finished()), task.message());
    }

    private void run(long job) {
        if (index.claim(job) != 1) return;
        try {
            for (Build build : index.builds(job)) {
                if (index.start(build.id()) != 1) continue;
                try {
                    publish(build);
                } catch (Exception failure) {
                    log.warn("索引重建失败，任务 {}，通道 {}，异常 {}", job, build.channel(), failure.getClass().getSimpleName());
                    index.fail(job, build.id(), "请核对制度版本、向量服务、模型维度和文件存储后重试");
                }
            }
        } finally {
            index.fail(job, null, "重建中断，请重新提交");
            index.finish(job);
        }
    }

    private void publish(Build build) throws IOException {
        var rows = corpus();
        if (!Arrays.equals(build.corpus(), digest(rows)) || models.indexEmbeddings.dimensions() != models.dimension) {
            throw new IllegalStateException("语料或向量维度已变化");
        }
        var store = SimpleVectorStore.builder(models.indexEmbeddings).build();
        store.add(rows.stream().map(row -> new Document(Long.toString(row.id()), row.content(), Map.of())).toList());
        String key = "indexes/" + UUID.randomUUID() + ".json";
        Path target = files.resolve(key);
        Files.createDirectories(target.getParent());
        store.save(target.toFile());
        var verified = SimpleVectorStore.builder(models.indexEmbeddings).build();
        verified.load(target.toFile());
        byte[] checksum = sha().digest(Files.readAllBytes(target));
        tx.executeWithoutResult(status -> {
            index.lock();
            if (!Arrays.equals(build.corpus(), digest(corpus())) || index.success(build.id(), key, checksum) != 1
                    || index.activate(build, models.name(build.channel()), models.chat(build.channel()) != null) != 1) {
                throw ApiException.conflict("当前语料已变化，请重新构建索引");
            }
        });
    }

    record Hits(Build build, List<String> ids) {}

    Hits search(Channel channel, String question) throws IOException {
        Build build = index.active(channel);
        if (unavailable(build, digest(corpus())) != null) throw new IllegalStateException("索引不可用");
        var store = SimpleVectorStore.builder(models.embeddings).build();
        store.load(files.resolve(build.artifact()).toFile());
        var matches = store.similaritySearch(SearchRequest.builder().query(question).topK(5).build());
        return new Hits(build, matches.stream().map(Document::getId).toList());
    }

    private String unavailable(Build build, byte[] hash) {
        if (build == null) return "请先重建制度索引";
        if (!models.embeddingName.equals(build.embeddingModel()) || models.dimension != build.dimension()
                || !Arrays.equals(build.corpus(), hash)) return "模型或制度已更新，请重建索引";
        if (build.artifact() == null || !build.artifact().matches("indexes/[a-f0-9-]{36}[.]json")) return "无效索引";
        try {
            byte[] current = sha().digest(Files.readAllBytes(files.resolve(build.artifact())));
            if (!Arrays.equals(current, build.checksum())) return "索引校验失败";
        } catch (IOException failure) {
            return "索引文件不可用";
        }
        return null;
    }

    private List<TextChunk> corpus() {
        return policies.corpus(LocalDate.now(clock.withZone(WireValues.BUSINESS_ZONE)));
    }

    private static byte[] digest(List<TextChunk> rows) {
        var hash = sha();
        for (var row : rows) {
            hash.update((row.id() + ":" + row.content().length() + ":").getBytes(StandardCharsets.UTF_8));
            hash.update(row.content().getBytes(StandardCharsets.UTF_8));
        }
        return hash.digest();
    }

    private static MessageDigest sha() {
        try { return MessageDigest.getInstance("SHA-256"); }
        catch (NoSuchAlgorithmException failure) { throw new IllegalStateException(failure); }
    }

    private static void authorize(SessionPrincipal actor) {
        actor.requirePermission("CENTER", "center.knowledge", "CAMPUS");
    }
}
