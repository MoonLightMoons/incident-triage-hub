package com.g01.incident.controller;

import com.g01.incident.common.Result;
import com.g01.incident.dto.LocalRuleChange;
import com.g01.incident.security.RequireRole;
import com.g01.incident.service.LocalRuleService;
import com.g01.incident.service.rule.LocalRuleEngine;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

import static com.g01.incident.common.enums.UserRole.ADMIN;

/** 本地规则评分配置接口（契约 #33-#34）：查询与整组更新，管理员可改。 */
@RestController
@RequestMapping("/api")
public class LocalRuleController {
    private final LocalRuleService localRules;

    public LocalRuleController(LocalRuleService localRules) {
        this.localRules = localRules;
    }

    @GetMapping("/local-rules")
    public Result<LocalRuleEngine.Config> localRules() {
        return Result.ok(localRules.get());
    }

    @PutMapping("/local-rules")
    @RequireRole(ADMIN)
    public Result<LocalRuleEngine.Config> updateLocalRules(@Valid @RequestBody LocalRuleChange body) {
        return Result.ok(localRules.update(body));
    }
}
