package com.g01.incident.dto;

import com.g01.incident.common.enums.SeverityCode;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

public record Band(@NotNull SeverityCode severityCode, @NotNull @Min(0) @Max(100) Integer scoreMin,
                   @NotNull @Min(0) @Max(100) Integer scoreMax) {}
