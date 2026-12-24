package com.g01.incident.dto;

import com.g01.incident.common.util.Texts;
import jakarta.validation.constraints.*;

import java.util.List;

import static com.g01.incident.common.util.Texts.trim;

public record LocalSignalTier(@NotNull @Min(1) @Max(100) Integer bonus,
                              @NotEmpty @Size(max=50) List<@NotBlank @Size(max=64) String> keywords,
                              @NotBlank @Size(max=1000) String affectedScope,
                              @NotBlank @Size(max=1000) String rootCauseGuess,
                              @NotBlank @Size(max=2000) String mitigationSteps) {
    public LocalSignalTier {
        keywords = keywords == null ? null : keywords.stream().map(Texts::trim).toList();
        affectedScope = trim(affectedScope);
        rootCauseGuess = trim(rootCauseGuess);
        mitigationSteps = trim(mitigationSteps);
    }
}
