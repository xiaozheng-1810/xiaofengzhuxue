package com.xiaofengzhuxue.recruitment.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public final class LocationDto {
    private LocationDto() {}

    public record Location(String locationId, String name, String address) {}
    public record Item(String itemId, String code, String name, boolean active, String address) {}
    public record Create(@NotBlank @Size(max = 64) String code, @NotBlank @Size(max = 120) String name,
                         @NotBlank @Size(max = 240) String address) {}
}
