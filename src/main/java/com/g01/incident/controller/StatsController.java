package com.g01.incident.controller;

import com.g01.incident.common.Result;
import com.g01.incident.common.enums.UserRole;
import com.g01.incident.mapper.StatsMapper;
import com.g01.incident.security.RequireRole;
import com.g01.incident.service.StatsService;
import java.util.List;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/stats")
@RequireRole(UserRole.ADMIN)
public class StatsController {
    private final StatsService stats;

    public StatsController(StatsService stats) {
        this.stats = stats;
    }

    @GetMapping("/severity-summary")
    public Result<List<StatsMapper.Summary>> summary(@ParameterObject StatsService.Filter filter) {
        return Result.ok(stats.summary(filter));
    }

    @GetMapping("/high-risk-assets")
    public Result<List<StatsMapper.Asset>> assets(@ParameterObject StatsService.Filter filter) {
        return Result.ok(stats.assets(filter));
    }

    @GetMapping("/ai-adoption-rate")
    public Result<StatsMapper.Adoption> adoption(@ParameterObject StatsService.Filter filter) {
        return Result.ok(stats.adoption(filter));
    }
}
