package com.g01.incident.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

public record LocalRuleChange(@NotNull @Size(min=5,max=5) List<@NotNull @Valid LocalAssetScore> assetScores,
                              @NotNull @Size(max=20) List<@NotNull @Valid LocalSignalTier> signalTiers) {}
