package com.g01.incident.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

public record LocalAssetScore(@NotNull @Min(1) @Max(5) Integer criticality,
                              @NotNull @Min(0) @Max(100) Integer score) {}
