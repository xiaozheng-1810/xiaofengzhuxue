package com.xiaofengzhuxue.maintenance.mapper;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.sql.*;
import java.util.*;
import java.util.zip.*;
import org.springframework.stereotype.Component;

/** Data-only snapshot. Neither SQL nor identifiers are read from the archive. */
@Component
public class SnapshotTables {
    private final ObjectMapper json;

    public SnapshotTables(ObjectMapper json) {
        this.json = json;
    }

    private record Column(String name, boolean binary) {}

    private static final Set<String> BUSINESS_TABLES = Set.of("""
            sys_user sys_role sys_permission sys_user_role sys_role_permission sys_dict_item stored_file student
            student_verification employer_unit employer_member unit_verification user_notice operation_log
            work_location work_location_version wage_rate job_post job_terms job_shift shift_application
            waitlist_invitation shift_assignment shift_leave_request shift_change_request monthly_hour_limit
            student_month attendance_case attendance_punch attendance_location_review attendance_request attendance_correction work_hour
            work_hour_revision work_hour_objection work_base_segment work_review_event work_extra_request
            work_extra_review work_extra_segment overtime_case overtime_decision publication_policy settlement_bill
            settlement_posting settlement_item settlement_appeal settlement_adjustment settlement_work_source
            settlement_subsidy_source kb_document kb_document_version kb_chunk qa_config qa_channel kb_rebuild_job
            kb_index_build qa_conversation qa_log qa_log_source qa_feedback qa_eval_case qa_eval_run qa_eval_result
            """.trim().split("\\s+"));

    // The deployment uses a dedicated schema. Flyway recreates DDL and triggers. Job records
    // reference local artifacts, so an isolated copy must never advertise the source jobs.
    private Map<String, List<Column>> schema(Connection db) throws SQLException {
        var tables = new LinkedHashMap<String, List<Column>>();
        try (var query = db.createStatement(); var rows = query.executeQuery("""
                SELECT c.table_name, c.column_name, c.data_type IN ('binary','varbinary','blob','longblob')
                FROM information_schema.columns c JOIN information_schema.tables t
                  ON t.table_schema = c.table_schema AND t.table_name = c.table_name
                WHERE c.table_schema = DATABASE() AND t.table_type = 'BASE TABLE'
                  AND c.table_name NOT IN ('backup_run','flyway_schema_history')
                  AND c.generation_expression = ''
                ORDER BY c.table_name IN ('work_hour_revision','settlement_posting'),
                         c.table_name, c.ordinal_position
                """)) {
            while (rows.next()) {
                String name = rows.getString(1);
                String column = rows.getString(2);
                if (!name.matches("[a-z0-9_]+") || !column.matches("[a-z0-9_]+")) throw new SQLException();
                tables.computeIfAbsent(name, ignored -> new ArrayList<>())
                        .add(new Column("`" + column + "`", rows.getBoolean(3)));
            }
        }
        if (!BUSINESS_TABLES.equals(tables.keySet())) throw new SQLException("Unexpected schema");
        return tables;
    }

    public String version(Connection db) throws SQLException {
        try (var query = db.createStatement(); var rows = query.executeQuery("""
                SELECT version FROM flyway_schema_history
                WHERE success = 1 AND version IS NOT NULL ORDER BY installed_rank DESC LIMIT 1
                """)) {
            if (!rows.next()) throw new SQLException();
            return rows.getString(1);
        }
    }

    public Map<String, Long> write(Connection db, ZipOutputStream zip) throws Exception {
        var counts = new LinkedHashMap<String, Long>();
        for (var table : schema(db).entrySet()) {
            String name = table.getKey();
            var columns = table.getValue();
            String fields = String.join(",", columns.stream().map(Column::name).toList());
            zip.putNextEntry(new ZipEntry("tables/" + name + ".jsonl"));
            long count = 0;
            try (var query = db.createStatement()) {
                query.setFetchSize(Integer.MIN_VALUE); // Connector/J streaming result
                try (var rows = query.executeQuery("SELECT " + fields + " FROM `" + name + "`")) {
                    while (rows.next()) {
                        Object[] values = new Object[columns.size()];
                        for (int i = 0; i < columns.size(); i++) {
                            values[i] = columns.get(i).binary() ? rows.getBytes(i + 1) : rows.getString(i + 1);
                        }
                        zip.write(json.writeValueAsBytes(values));
                        zip.write('\n');
                        count++;
                    }
                }
            }
            zip.closeEntry();
            counts.put(name, count);
        }
        return counts;
    }

    public int restore(Connection db, ZipFile zip, Map<String, Long> counts) throws Exception {
        var tables = schema(db);
        if (!tables.keySet().equals(counts.keySet())) throw new IOException("Schema mismatch");
        try (var sql = db.createStatement()) {
            // This connection is dedicated to a newly migrated, empty demo database.
            // Load immutable evidence before the parent status rows checked by V4 triggers.
            sql.execute("SET FOREIGN_KEY_CHECKS=0");
            for (var table : tables.entrySet()) {
                String name = table.getKey();
                if (Set.of("sys_role", "sys_permission", "sys_role_permission", "sys_dict_item",
                        "publication_policy", "qa_config", "qa_channel").contains(name)) {
                    sql.executeUpdate("DELETE FROM `" + name + "`"); // only Flyway seeds
                }
                load(db, zip, name, table.getValue());
                try (var rows = sql.executeQuery("SELECT COUNT(*) FROM `" + name + "`")) {
                    if (!rows.next() || rows.getLong(1) != counts.get(name)) throw new IOException("Count mismatch");
                }
            }
            sql.execute("SET FOREIGN_KEY_CHECKS=1");
            verifyReferences(db);
            try (var rows = sql.executeQuery("SELECT COUNT(*) FROM settlement_posting WHERE status='FINALIZED'")) {
                rows.next();
                return rows.getInt(1);
            }
        }
    }

    // MySQL does not revalidate existing data when FOREIGN_KEY_CHECKS is re-enabled.
    // Check composite references together, including the qa_channel / kb_index_build cycle.
    private void verifyReferences(Connection db) throws SQLException {
        try (var metadata = db.createStatement(); var checks = db.createStatement();
             var keys = metadata.executeQuery("""
                SELECT table_name, referenced_table_name,
                       GROUP_CONCAT(CONCAT('c.`', column_name, '` IS NOT NULL') ORDER BY ordinal_position SEPARATOR ' AND '),
                       GROUP_CONCAT(CONCAT('c.`', column_name, '`=p.`', referenced_column_name, '`')
                                    ORDER BY ordinal_position SEPARATOR ' AND ')
                FROM information_schema.key_column_usage
                WHERE table_schema=DATABASE() AND referenced_table_schema=DATABASE() AND table_name <> 'backup_run'
                GROUP BY table_name, constraint_name, referenced_table_name
                """)) {
            while (keys.next()) {
                String child = keys.getString(1);
                String parent = keys.getString(2);
                if (!BUSINESS_TABLES.contains(child) || !BUSINESS_TABLES.contains(parent)) {
                    throw new SQLException("Unexpected foreign key");
                }
                String query = "SELECT 1 FROM `" + child + "` c WHERE " + keys.getString(3)
                        + " AND NOT EXISTS (SELECT 1 FROM `" + parent + "` p WHERE " + keys.getString(4) + ") LIMIT 1";
                try (var orphan = checks.executeQuery(query)) {
                    if (orphan.next()) throw new SQLException("Invalid restored reference");
                }
            }
        }
    }

    private void load(Connection db, ZipFile zip, String table, List<Column> columns) throws Exception {
        String fields = String.join(",", columns.stream().map(Column::name).toList());
        String params = String.join(",", Collections.nCopies(columns.size(), "?"));
        var entry = zip.getEntry("tables/" + table + ".jsonl");
        try (var input = new BufferedReader(new InputStreamReader(zip.getInputStream(entry), StandardCharsets.UTF_8));
             var insert = db.prepareStatement("INSERT INTO `" + table + "` (" + fields + ") VALUES (" + params + ")")) {
            int batch = 0;
            for (String line; (line = input.readLine()) != null; ) {
                var row = json.readValue(line, String[].class);
                if (row.length != columns.size()) throw new IOException("Invalid row");
                for (int i = 0; i < columns.size(); i++) {
                    if (columns.get(i).binary() && row[i] != null) {
                        insert.setBytes(i + 1, Base64.getDecoder().decode(row[i]));
                    } else {
                        insert.setString(i + 1, row[i]);
                    }
                }
                insert.addBatch();
                if (++batch % 100 == 0) insert.executeBatch();
            }
            if (batch % 100 != 0) insert.executeBatch();
        }
    }

    public Map<String, String> files(Connection db) throws SQLException {
        var files = new TreeMap<String, String>();
        try (var query = db.createStatement(); var rows = query.executeQuery("""
                SELECT CONCAT(IF(purpose='POLICY_ORIGINAL','policies/',''), storage_key), LOWER(HEX(sha256))
                  FROM stored_file
                UNION ALL
                SELECT artifact_key, LOWER(HEX(artifact_sha256)) FROM kb_index_build
                  WHERE status='SUCCEEDED'
                """)) {
            while (rows.next()) {
                String key = rows.getString(1);
                String hash = rows.getString(2);
                if (key == null || hash == null || !hash.equals(files.getOrDefault(key, hash))) {
                    throw new SQLException("Invalid file metadata");
                }
                files.put(key, hash);
            }
        }
        return files;
    }
}
