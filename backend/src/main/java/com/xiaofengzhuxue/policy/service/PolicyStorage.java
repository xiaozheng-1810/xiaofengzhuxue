package com.xiaofengzhuxue.policy.service;

import com.xiaofengzhuxue.common.api.ApiException;
import com.xiaofengzhuxue.policy.mapper.PolicyMapper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Component
public class PolicyStorage {
    private static final Logger log = LoggerFactory.getLogger(PolicyStorage.class);
    private final Path directory;
    private final PolicyMapper mapper;

    public PolicyStorage(@Value("${app.proof-directory}") String dataDirectory, PolicyMapper mapper) {
        this.directory = Path.of(dataDirectory).resolve("policies").toAbsolutePath().normalize();
        this.mapper = mapper;
    }

    public long save(PolicyText.Upload upload, long actor) {
        String key = UUID.randomUUID().toString();
        Path target = directory.resolve(key);
        try {
            Files.createDirectories(directory);
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    if (status == STATUS_ROLLED_BACK) {
                        try {
                            Files.deleteIfExists(target);
                        } catch (IOException failure) {
                            log.warn("未能清理已回滚的制度文件 {}", key, failure);
                        }
                    }
                }
            });
            Files.write(target, upload.bytes(), StandardOpenOption.CREATE_NEW);
            mapper.store(key, upload.filename(), upload.media(), upload.bytes().length,
                    MessageDigest.getInstance("SHA-256").digest(upload.bytes()), actor);
            return mapper.inserted();
        } catch (IOException | NoSuchAlgorithmException failure) {
            throw new IllegalStateException("无法保存制度原文", failure);
        }
    }

    public FileSystemResource resource(String key) {
        Path file = directory.resolve(key).normalize();
        if (!directory.equals(file.getParent()) || !Files.isRegularFile(file)) throw ApiException.notFound();
        return new FileSystemResource(file);
    }
}
