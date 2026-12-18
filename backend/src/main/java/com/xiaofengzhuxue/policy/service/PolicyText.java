package com.xiaofengzhuxue.policy.service;

import com.xiaofengzhuxue.common.api.ApiException;
import com.xiaofengzhuxue.policy.dto.PolicyDto.Type;
import com.xiaofengzhuxue.policy.mapper.PolicyMapper.NewChunk;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.hwpf.HWPFDocument;
import org.apache.poi.hwpf.extractor.WordExtractor;
import org.apache.poi.xwpf.extractor.XWPFWordExtractor;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.springframework.http.HttpStatus;
import org.springframework.web.multipart.MultipartFile;

public final class PolicyText {
    private static final int MAX_TEXT = 300_000;
    private static final int CHUNK_SIZE = 1600;
    private static final Pattern CLAUSE = Pattern.compile("^(?:#{1,6}\\s+)?(第[〇零一二三四五六七八九十百千0-9]+条|[0-9]+[、．.](?=\\s|[^0-9])).*");

    private PolicyText() {}

    public static Upload read(Type type, MultipartFile file) {
        if (file.isEmpty()) throw ApiException.invalid("file", "请选择有内容的制度文件");
        if (file.getSize() > 10 * 1024 * 1024) {
            throw new ApiException(HttpStatus.PAYLOAD_TOO_LARGE, "FILE_TOO_LARGE", "制度文件不能超过 10MB");
        }
        try {
            byte[] bytes = file.getBytes();
            String filename = filename(file.getOriginalFilename());
            String lower = filename.toLowerCase(java.util.Locale.ROOT);
            String text;
            String media;
            switch (type) {
                case PDF -> {
                    if (!lower.endsWith(".pdf")) throw invalidType();
                    try (var doc = PDDocument.load(bytes)) {
                        if (doc.getNumberOfPages() > 300) throw ApiException.invalid("file", "制度 PDF 最多 300 页");
                        text = new PDFTextStripper().getText(doc);
                    }
                    media = "application/pdf";
                }
                case WORD -> {
                    var source = new ByteArrayInputStream(bytes);
                    if (lower.endsWith(".docx")) {
                        try (var doc = new XWPFDocument(source); var extractor = new XWPFWordExtractor(doc)) {
                            text = extractor.getText();
                        }
                        media = "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
                    } else if (lower.endsWith(".doc")) {
                        try (var doc = new HWPFDocument(source); var extractor = new WordExtractor(doc)) {
                            text = extractor.getText();
                        }
                        media = "application/msword";
                    } else throw invalidType();
                }
                case MARKDOWN -> {
                    if (!lower.endsWith(".md") && !lower.endsWith(".markdown")) throw invalidType();
                    text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString().strip();
                    if (text.indexOf(0) >= 0) throw invalidType();
                    media = "text/markdown";
                }
                default -> throw invalidType();
            }
            text = text.replace("\uFEFF", "").replace("\u0000", "").strip();
            if (text.isEmpty()) throw ApiException.invalid("file", "未提取到可检索的文字，请提供带文字层的文件");
            if (text.length() > MAX_TEXT) throw ApiException.invalid("file", "原文提取后不能超过 30 万字");
            return new Upload(bytes, filename, media, split(text));
        } catch (IOException | IllegalArgumentException | org.apache.poi.ooxml.POIXMLException failure) {
            throw ApiException.invalid("file", "文件无法读取，请检查格式、编码和加密设置");
        }
    }

    private static List<NewChunk> split(String text) {
        var chunks = new ArrayList<NewChunk>();
        var section = new StringBuilder();
        String clause = "导言";
        for (String line : text.lines().toList()) {
            var heading = CLAUSE.matcher(line.strip());
            if (heading.matches()) {
                append(chunks, clause, section.toString());
                section.setLength(0);
                clause = heading.group(1);
            }
            if (!section.isEmpty()) section.append('\n');
            section.append(line);
        }
        append(chunks, clause, section.toString());
        return chunks;
    }

    private static void append(List<NewChunk> chunks, String clause, String section) {
        int offset = 0;
        while (offset < section.length()) {
            int end = Math.min(section.length(), offset + CHUNK_SIZE);
            if (end < section.length()) {
                int line = section.lastIndexOf('\n', end);
                if (line > offset + CHUNK_SIZE / 2) end = line + 1;
                if (Character.isHighSurrogate(section.charAt(end - 1))) end--;
            }
            String content = section.substring(offset, end).strip();
            if (!content.isEmpty()) chunks.add(new NewChunk(chunks.size() + 1, clause, content));
            offset = end;
        }
    }

    private static String filename(String name) {
        if (name == null) throw invalidType();
        String normalized = name.replace('\\', '/');
        String base = normalized.substring(normalized.lastIndexOf('/') + 1).replaceAll("\\p{Cntrl}", "").strip();
        if (base.isEmpty() || base.length() > 255) throw ApiException.invalid("file", "文件名须为 1 至 255 个字符");
        return base;
    }

    private static ApiException invalidType() {
        return new ApiException(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "UNSUPPORTED_MEDIA_TYPE",
                "文件格式须与所选制度类型一致");
    }

    public record Upload(byte[] bytes, String filename, String media, List<NewChunk> chunks) {}
}
