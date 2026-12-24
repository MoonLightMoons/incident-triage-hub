package com.g01.incident.dto;

import jakarta.validation.constraints.*;

import static com.g01.incident.common.util.Texts.trim;

public record NewAsset(@NotBlank @Size(max=32) String assetCode,
                       @NotBlank @Size(max=100) String assetName, @NotBlank @Size(max=64) String category,
                       @NotNull @Min(1) @Max(5) Integer criticality, @Size(max=64) String ownerName,
                       @NotNull @Positive Integer slaResponseMin, @Min(0) @Max(1) Integer status) {
    public NewAsset {
        assetCode = trim(assetCode);
        assetName = trim(assetName);
        category = trim(category);
        ownerName = trim(ownerName);
        if (status == null) status = 1;
    }
}
