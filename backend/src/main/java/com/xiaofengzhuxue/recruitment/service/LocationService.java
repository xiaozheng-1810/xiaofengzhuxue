package com.xiaofengzhuxue.recruitment.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.xiaofengzhuxue.audit.service.OperationAudit;
import com.xiaofengzhuxue.common.api.ApiException;
import com.xiaofengzhuxue.common.api.PageResponse;
import com.xiaofengzhuxue.common.api.WireValues;
import com.xiaofengzhuxue.dictionary.dto.DictionaryQuery;
import com.xiaofengzhuxue.identity.service.SessionPrincipal;
import com.xiaofengzhuxue.recruitment.dto.LocationDto;
import com.xiaofengzhuxue.recruitment.entity.LocationRow;
import com.xiaofengzhuxue.recruitment.mapper.LocationMapper;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.MultiFormatWriter;
import com.google.zxing.WriterException;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Set;
import javax.imageio.ImageIO;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class LocationService {
    private static final SecureRandom RANDOM = new SecureRandom();
    private final LocationMapper mapper;
    private final OperationAudit audit;

    public LocationService(LocationMapper mapper, OperationAudit audit) {
        this.mapper = mapper;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public PageResponse<LocationDto.Item> adminList(SessionPrincipal actor, DictionaryQuery query) {
        actor.requireAdminPermission("dictionary.read");
        String keyword = keyword(query.getKeyword());
        var rows = mapper.list(query.getActive(), keyword, query.getPageSize(), query.offset()).stream()
                .map(LocationService::item).toList();
        return new PageResponse<>(rows, query.getPage(), query.getPageSize(), mapper.count(query.getActive(), keyword));
    }

    @Transactional(readOnly = true)
    public PageResponse<LocationDto.Location> employerList(SessionPrincipal actor, DictionaryQuery query) {
        actor.requirePermission("EMPLOYER", "employer.recruitment", "OWN_UNIT");
        actor.requireQualification();
        String keyword = keyword(query.getKeyword());
        var rows = mapper.list(true, keyword, query.getPageSize(), query.offset()).stream()
                .map(LocationService::view).toList();
        return new PageResponse<>(rows, query.getPage(), query.getPageSize(), mapper.count(true, keyword));
    }

    @Transactional
    public LocationDto.Item create(SessionPrincipal actor, LocationDto.Create request) {
        actor.requireAdminPermission("dictionary.write");
        byte[] token = new byte[24];
        RANDOM.nextBytes(token);
        try {
            mapper.create(request.code().strip(), token);
        } catch (DuplicateKeyException conflict) {
            throw ApiException.duplicate("地点编码已存在");
        }
        long id = mapper.lastInsertId();
        mapper.appendVersion(id, 1, request.name().strip(), request.address().strip());
        audit.success(actor, "LOCATION_CREATE", "LOCATION", id);
        return item(mapper.find(id));
    }

    @Transactional
    public LocationDto.Item update(SessionPrincipal actor, String key, JsonNode changes) {
        actor.requireAdminPermission("dictionary.write");
        long id = WireValues.id(key);
        if (mapper.lock(id) == null) throw ApiException.notFound();
        var current = mapper.find(id);
        validatePatch(changes);
        String name = text(changes, "name", current.name(), 120);
        String address = text(changes, "address", current.address(), 240);
        String status = current.status();
        if (changes.has("active")) {
            if (!changes.get("active").isBoolean()) throw ApiException.invalid("active", "状态须为布尔值");
            status = changes.get("active").asBoolean() ? "ACTIVE" : "DISABLED";
        }
        if (!name.equals(current.name()) || !address.equals(current.address())) {
            mapper.appendVersion(id, current.revisionNo() + 1, name, address);
        }
        mapper.status(id, status);
        audit.success(actor, "LOCATION_UPDATE", "LOCATION", id);
        return item(mapper.find(id));
    }

    public byte[] qr(SessionPrincipal actor, String id) {
        actor.requirePermission("EMPLOYER", "employer.recruitment", "OWN_UNIT");
        actor.requireQualification();
        var location = mapper.find(WireValues.id(id));
        if (location == null || !"ACTIVE".equals(location.status())) throw ApiException.notFound();
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(location.publicToken());
        try {
            var matrix = new MultiFormatWriter().encode(token, BarcodeFormat.QR_CODE, 280, 280);
            var image = new BufferedImage(matrix.getWidth(), matrix.getHeight(), BufferedImage.TYPE_BYTE_BINARY);
            for (int y = 0; y < matrix.getHeight(); y++) {
                for (int x = 0; x < matrix.getWidth(); x++) {
                    image.setRGB(x, y, matrix.get(x, y) ? 0xff000000 : 0xffffffff);
                }
            }
            var output = new ByteArrayOutputStream();
            ImageIO.write(image, "PNG", output);
            return output.toByteArray();
        } catch (WriterException | IOException failure) {
            throw new IllegalStateException("无法生成地点二维码", failure);
        }
    }

    private static void validatePatch(JsonNode changes) {
        if (changes == null || !changes.isObject() || changes.isEmpty()) {
            throw ApiException.invalid("body", "请填写要修改的字段");
        }
        changes.fieldNames().forEachRemaining(field -> {
            if (!Set.of("name", "address", "active").contains(field)) {
                throw ApiException.invalid(field, "该字段不可修改");
            }
        });
    }

    private static String text(JsonNode node, String field, String fallback, int max) {
        if (!node.has(field)) return fallback;
        var value = node.get(field);
        if (!value.isTextual() || value.textValue().isBlank() || value.textValue().length() > max) {
            throw ApiException.invalid(field, "请输入有效内容");
        }
        return value.textValue().strip();
    }

    public static LocationDto.Location view(LocationRow row) {
        return new LocationDto.Location(Long.toString(row.id()), row.name(), row.address());
    }

    private static LocationDto.Item item(LocationRow row) {
        return new LocationDto.Item(Long.toString(row.id()), row.locationCode(), row.name(),
                "ACTIVE".equals(row.status()), row.address());
    }

    public static String keyword(String input) {
        return input == null || input.isBlank() ? null
                : input.strip().replace("!", "!!").replace("%", "!%").replace("_", "!_");
    }
}
