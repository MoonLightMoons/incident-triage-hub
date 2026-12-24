package com.g01.incident.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import static com.g01.incident.common.util.Texts.normalize;

public record Login(@NotBlank @Size(max=32) String username, String password) {
    public Login { username = normalize(username); }
}
