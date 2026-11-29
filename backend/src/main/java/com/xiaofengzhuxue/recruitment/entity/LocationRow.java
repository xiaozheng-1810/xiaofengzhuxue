package com.xiaofengzhuxue.recruitment.entity;

public record LocationRow(long id, String locationCode, String status, byte[] publicToken, long versionId,
                          int revisionNo, String name, String address) {}
