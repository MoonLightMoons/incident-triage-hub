package com.g01.incident.dto;

import jakarta.validation.constraints.*;

import static com.g01.incident.common.util.Texts.normalize;
import static com.g01.incident.common.util.Texts.trim;

public record Register(@NotNull @Pattern(regexp="[a-z0-9_]{3,32}") String username,
                       String password, @NotBlank @Size(max=64) String realName,
                       @Size(max=100) String department, @Size(max=32) String phone) {
    public Register {
        username = normalize(username);
        realName = trim(realName);
        department = trim(department);
        phone = trim(phone);
    }
}
