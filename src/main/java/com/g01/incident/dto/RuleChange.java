package com.g01.incident.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.util.List;

import static com.g01.incident.common.util.Texts.trim;

public record RuleChange(@Size(min=1,max=32) String severityName, @Positive Integer slaResolveHours,
                         @Size(max=500) String aiPromptHint, @Size(min=4,max=4) List<@NotNull @Valid Band> scoreBands) {
    public RuleChange {
        severityName = trim(severityName);
        aiPromptHint = trim(aiPromptHint);
    }
}
