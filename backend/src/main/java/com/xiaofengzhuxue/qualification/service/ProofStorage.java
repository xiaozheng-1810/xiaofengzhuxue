package com.xiaofengzhuxue.qualification.service;

import com.xiaofengzhuxue.common.api.ApiException;
import com.xiaofengzhuxue.qualification.entity.ProofFile;
import com.xiaofengzhuxue.qualification.mapper.QualificationMapper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

@Component
public class ProofStorage {
    private static final Logger log = LoggerFactory.getLogger(ProofStorage.class);
    private static final int MAX_BYTES = 10 * 1024 * 1024;
    private final Path directory;
    private final QualificationMapper mapper;

    public ProofStorage(@Value("${app.proof-directory}") String directory, QualificationMapper mapper) {
        this.directory = Path.of(directory).toAbsolutePath().normalize();
        this.mapper = mapper;
    }

    public long store(MultipartFile upload, long actor) {
        if (upload.isEmpty()) {
            throw ApiException.invalid("proof", "请提供有效的经营证明");
        }
        if (upload.getSize() > MAX_BYTES) {
            throw new ApiException(HttpStatus.PAYLOAD_TOO_LARGE, "FILE_TOO_LARGE", "经营证明不能超过 10MB");
        }
        String key = UUID.randomUUID().toString();
        Path target = directory.resolve(key);
        try {
            byte[] bytes = upload.getBytes();
            String type = mediaType(bytes);
            Files.createDirectories(directory);
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    if (status == STATUS_ROLLED_BACK) {
                        removeRolledBackFile(target);
                    }
                }
            });
            Files.write(target, bytes, java.nio.file.StandardOpenOption.CREATE_NEW);
            mapper.storeProof(key, safeName(upload.getOriginalFilename()), type, bytes.length,
                    MessageDigest.getInstance("SHA-256").digest(bytes), actor);
            return mapper.lastInsertId();
        } catch (IOException | NoSuchAlgorithmException error) {
            throw new IllegalStateException("无法保存经营证明", error);
        }
    }

    public FileSystemResource resource(ProofFile proof) {
        Path path = directory.resolve(proof.storageKey()).normalize();
        if (!path.getParent().equals(directory) || !Files.isRegularFile(path)) {
            throw ApiException.notFound();
        }
        return new FileSystemResource(path);
    }

    private static String mediaType(byte[] bytes) {
        String signature = HexFormat.of().formatHex(bytes, 0, Math.min(bytes.length, 8));
        if (signature.startsWith("255044462d")) {
            return "application/pdf";
        }
        if (signature.startsWith("ffd8ff")) {
            return "image/jpeg";
        }
        if (signature.equals("89504e470d0a1a0a")) {
            return "image/png";
        }
        throw new ApiException(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "UNSUPPORTED_MEDIA_TYPE",
                "经营证明须为 PDF、JPEG 或 PNG");
    }

    private static String safeName(String filename) {
        if (filename == null) {
            return "经营证明";
        }
        String basename = filename.replace('\\', '/');
        basename = basename.substring(basename.lastIndexOf('/') + 1).replaceAll("\\p{Cntrl}", "").strip();
        if (basename.isEmpty()) {
            return "经营证明";
        }
        return basename.substring(0, Math.min(basename.length(), 255));
    }

    private static void removeRolledBackFile(Path target) {
        try {
            Files.deleteIfExists(target);
        } catch (IOException error) {
            log.error("无法清理已回滚的证明文件 {}", target.getFileName());
        }
    }
}
