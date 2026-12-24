package com.g01.incident.vo;

import com.g01.incident.common.enums.SeverityCode;

public record Rule(long id, SeverityCode severityCode, String severityName, int scoreMin,
                   int scoreMax, int slaResolveHours, String aiPromptHint) {}
