package com.g01.incident.service;

import com.g01.incident.mapper.StatsMapper;
import java.time.OffsetDateTime;
import java.util.List;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Service;

@Service
public class StatsService {
    private final StatsMapper mapper;

    public StatsService(StatsMapper mapper) {
        this.mapper = mapper;
    }

    public record Filter(
            @DateTimeFormat(iso=DateTimeFormat.ISO.DATE_TIME) OffsetDateTime createdFrom,
            @DateTimeFormat(iso=DateTimeFormat.ISO.DATE_TIME) OffsetDateTime createdTo) {
        StatsMapper.Window window() {
            var start = IncidentQueryService.toUtcOrNull(createdFrom, "createdFrom");
            var end = IncidentQueryService.toUtcOrNull(createdTo, "createdTo");
            IncidentQueryService.validateWindow(start, end);
            return new StatsMapper.Window(start, end);
        }
    }

    public List<StatsMapper.Summary> summary(Filter filter) {
        return mapper.summary(filter.window());
    }

    public List<StatsMapper.Asset> assets(Filter filter) {
        return mapper.assets(filter.window());
    }

    public StatsMapper.Adoption adoption(Filter filter) {
        return mapper.adoption(filter.window());
    }
}
