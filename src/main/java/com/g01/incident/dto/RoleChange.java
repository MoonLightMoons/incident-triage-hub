package com.g01.incident.dto;

import com.g01.incident.common.enums.UserRole;
import jakarta.validation.constraints.NotNull;

public record RoleChange(@NotNull UserRole role) {}
