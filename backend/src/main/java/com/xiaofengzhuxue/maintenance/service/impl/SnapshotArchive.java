package com.xiaofengzhuxue.maintenance.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.xiaofengzhuxue.common.api.ApiException;
import com.xiaofengzhuxue.maintenance.entity.BackupRun;
import com.xiaofengzhuxue.maintenance.mapper.SnapshotTables;
import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.sql.*;
import java.time.Instant;
import java.util.*;
import java.util.zip.*;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.stereotype.Component;

@Component
class SnapshotArchive {
    private final DataSource source;
    private final SnapshotTables tables;
    private final ObjectMapper json;
    private final Path files;
    private final Path backups;
    private final String url;
    private final String user;
    private final String password;

    SnapshotArchive(DataSource source, SnapshotTables tables, ObjectMapper json,
                    @Value("${app.proof-directory}") String files,
                    @Value("${APP_BACKUP_DIR:./data/backups}") String backups,
                    @Value("${APP_RESTORE_DB_URL:}") String url,
                    @Value("${APP_RESTORE_DB_USER:${spring.datasource.username}}") String user,
                    @Value("${APP_RESTORE_DB_PASSWORD:${spring.datasource.password}}") String password) {
        this.source = source;
        this.tables = tables;
        this.json = json;
        this.files = Path.of(files).toAbsolutePath().normalize();
        this.backups = Path.of(backups).toAbsolutePath().normalize();
        this.url = url;
        this.user = user;
        this.password = password;
    }

    record Manifest(String createdAt, String flywayVersion, Map<String, Long> rows, Map<String, String> files) {}
    record Result(String key, String sha, String message) {}

    boolean filesAvailable() { return writable(files); }
    boolean backupsAvailable() { return writable(backups); }
    boolean restoreConfigured() { return url.startsWith("jdbc:mysql://"); }

    private static boolean writable(Path dir) {
        try {
            Files.createDirectories(dir);
            return Files.isReadable(dir) && Files.isWritable(dir);
        } catch (IOException e) {
            return false;
        }
    }

    Result create() throws Exception {
        Files.createDirectories(backups);
        String key = UUID.randomUUID() + ".zip";
        Path output = backups.resolve(key);
        try (var db = source.getConnection();
             var zip = new ZipOutputStream(new BufferedOutputStream(Files.newOutputStream(output, StandardOpenOption.CREATE_NEW)))) {
            db.setTransactionIsolation(Connection.TRANSACTION_REPEATABLE_READ);
            db.setReadOnly(true);
            db.setAutoCommit(false);
            String version = tables.version(db); // first consistent read
            verifyIndexes(db);
            var manifest = new Manifest(Instant.now().toString(), version, tables.write(db, zip), tables.files(db));
            db.commit();
            // Every file has an immutable UUID key and is published before its DB transaction commits.
            for (var entry : manifest.files().entrySet()) {
                Path file = resolve(files, entry.getKey());
                if (!file.toRealPath().startsWith(files.toRealPath())) throw new IOException("Invalid file");
                zip.putNextEntry(new ZipEntry("files/" + entry.getKey()));
                try (var input = Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS)) {
                    check(entry.getValue(), copy(input, zip));
                }
                zip.closeEntry();
            }
            zip.putNextEntry(new ZipEntry("manifest.json"));
            zip.write(json.writeValueAsBytes(manifest));
            zip.closeEntry();
        } catch (Exception e) {
            Files.deleteIfExists(output);
            throw e;
        }
        return new Result(key, digest(output), "备份完成");
    }

    Path verified(BackupRun backup) {
        try {
            if (backup != null && "SUCCEEDED".equals(backup.status()) && backup.artifactKey() != null
                    && backup.artifactKey().matches("[a-f0-9-]{36}[.]zip")) {
                var file = backups.resolve(backup.artifactKey());
                check(backup.artifactSha256(), digest(file));
                return file;
            }
        } catch (IOException | GeneralSecurityException ignored) {
            // Do not return internal paths or driver details to the operator.
        }
        throw ApiException.conflict("备份文件缺失或校验失败");
    }

    Result restore(BackupRun run, BackupRun backup) throws Exception {
        Path archive = verified(backup);
        if (!restoreConfigured()) throw ApiException.conflict("尚未配置隔离恢复环境");
        try (var zip = new ZipFile(archive.toFile());
             var db = DriverManager.getConnection(url, user, password)) {
            var manifest = json.readValue(zip.getInputStream(zip.getEntry("manifest.json")), Manifest.class);
            requireEmptyTarget(db);
            Path directory = Files.createDirectory(backups.resolve("restore-" + run.id()));
            Path output = Files.createDirectory(directory.resolve("files"));
            for (var entry : manifest.files().entrySet()) {
                Path dest = resolve(output, entry.getKey());
                Files.createDirectories(dest.getParent());
                try (var input = zip.getInputStream(zip.getEntry("files/" + entry.getKey()));
                     var file = Files.newOutputStream(dest, StandardOpenOption.CREATE_NEW)) {
                    check(entry.getValue(), copy(input, file));
                }
            }
            // Migrations must use the same checked and locked target connection.
            Flyway.configure().dataSource(new SingleConnectionDataSource(db, true)).load().migrate();
            if (!manifest.flywayVersion().equals(tables.version(db))) throw new IOException("Version mismatch");
            db.setAutoCommit(false);
            try {
                int finalized = tables.restore(db, zip, manifest.rows());
                if (!manifest.files().equals(tables.files(db))) throw new IOException("File list mismatch");
                verifyIndexes(db);
                recordRestore(db, run);
                db.commit();
                return new Result(null, null, "隔离库恢复成功，已校验 " + manifest.rows().size() + " 张表、"
                        + manifest.files().size() + " 个文件，含 " + finalized + " 条已定稿月单");
            } catch (Exception e) {
                db.rollback();
                throw e;
            }
        }
    }

    private static void requireEmptyTarget(Connection db) throws SQLException {
        String catalog = db.getCatalog();
        if (catalog == null || !catalog.matches("[a-zA-Z0-9_]+_restore")) {
            throw ApiException.conflict("隔离库名称须以 _restore 结尾");
        }
        try (var query = db.createStatement()) {
            try (var rows = query.executeQuery("SELECT DATABASE()")) {
                if (!rows.next() || !catalog.equals(rows.getString(1))) throw ApiException.conflict("隔离库名称不匹配");
            }
            query.execute("SET time_zone = '+00:00'");
            try (var rows = query.executeQuery("SELECT GET_LOCK(CONCAT('xf:',MD5(DATABASE())),0)")) {
                if (!rows.next() || rows.getInt(1) != 1) throw ApiException.conflict("隔离库正在使用");
            }
            try (var rows = query.executeQuery("SHOW TABLES")) {
                if (rows.next()) throw ApiException.conflict("隔离库非空，已拒绝覆盖");
            }
        }
    }

    private static void verifyIndexes(Connection db) throws SQLException {
        try (var sql = db.createStatement(); var rows = sql.executeQuery("""
                SELECT 1 FROM qa_channel c LEFT JOIN kb_index_build b ON b.id=c.active_index_id AND b.channel_id=c.id
                WHERE c.active_index_id IS NOT NULL AND (b.artifact_key IS NULL OR b.status <> 'SUCCEEDED'
                  OR b.artifact_sha256 IS NULL OR BINARY c.embedding_model <> BINARY b.embedding_model
                  OR c.embedding_dimension <> b.embedding_dimension)
                LIMIT 1
                """)) {
            if (rows.next()) throw ApiException.conflict("通道索引与向量模型不匹配");
        }
    }

    private static void recordRestore(Connection db, BackupRun run) throws SQLException {
        try (var insert = db.prepareStatement("""
                INSERT INTO operation_log(actor_user_id, actor_role_code, action_code, target_type_code,
                                          target_id, trace_id, result_code, summary)
                VALUES ((SELECT id FROM sys_user WHERE id=?), 'ADMIN','RESTORE_FINISH','BACKUP',?,?,'OK',?)
                """)) {
            insert.setLong(1, run.requestedById());
            insert.setLong(2, run.sourceBackupId());
            insert.setString(3, run.traceId());
            insert.setString(4, "已恢复至隔离库，恢复任务 " + run.id());
            insert.executeUpdate();
        }
    }

    void journal(BackupRun run, String status) throws IOException {
        Files.createDirectories(backups);
        Files.writeString(backups.resolve("run-" + run.id() + "-" + run.traceId() + ".log"),
                Instant.now() + " " + run.operationCode() + " " + status + " source=" + run.sourceBackupId() + "\n",
                StandardOpenOption.CREATE_NEW);
    }

    static Path resolve(Path root, String key) throws IOException {
        if (!key.matches("(?:(?:policies/)?[a-f0-9-]{36}|indexes/[a-f0-9-]{36}[.]json)")) {
            throw new IOException("Invalid file key");
        }
        return root.resolve(key);
    }

    private static String digest(Path path) throws IOException, GeneralSecurityException {
        try (var input = Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS)) {
            return copy(input, OutputStream.nullOutputStream());
        }
    }

    private static String copy(InputStream input, OutputStream out) throws IOException, GeneralSecurityException {
        var sha = MessageDigest.getInstance("SHA-256");
        new DigestInputStream(input, sha).transferTo(out);
        return HexFormat.of().formatHex(sha.digest());
    }

    private static void check(String expected, String actual) throws IOException {
        if (!actual.equals(expected)) throw new IOException("Checksum mismatch");
    }
}
