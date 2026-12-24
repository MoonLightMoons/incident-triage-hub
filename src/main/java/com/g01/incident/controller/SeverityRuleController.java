package com.g01.incident.controller;

import com.g01.incident.common.Result;
import com.g01.incident.dto.RuleChange;
import com.g01.incident.security.RequireRole;
import com.g01.incident.service.CatalogService;
import com.g01.incident.vo.Rule;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.List;

import static com.g01.incident.common.enums.UserRole.ADMIN;

/** 故障分级规则接口（契约 #13-#14）：查询四档规则、修改档位或分数区间。 */
@RestController
@RequestMapping("/api")
@Validated
public class SeverityRuleController {
    private final CatalogService catalog;

    public SeverityRuleController(CatalogService catalog) {
        this.catalog = catalog;
    }

    @GetMapping("/severity-rules")
    public Result<List<Rule>> rules() {
        return Result.ok(catalog.rules(false));
    }

    @PutMapping("/severity-rules/{id}")
    @RequireRole(ADMIN)
    public Result<List<Rule>> rules(@PathVariable @Positive long id, @Valid @RequestBody RuleChange body) {
        return Result.ok(catalog.updateRules(id, body));
    }
}
