package com.g01.incident.dto;

import jakarta.validation.constraints.*;

import static com.g01.incident.common.util.Texts.trim;

public record AssetChange(@Size(min=1,max=100) String assetName, @Size(min=1,max=64) String category,
                          @Min(1) @Max(5) Integer criticality, @Size(max=64) String ownerName,
                          @Positive Integer slaResponseMin, @Min(0) @Max(1) Integer status) {
    public AssetChange {
        assetName = trim(assetName);
        category = trim(category);
        ownerName = trim(ownerName);
    }
}
