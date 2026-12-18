package com.g01.incident.foundation;

import com.g01.incident.common.PageResponse;
import com.g01.incident.common.Result;
import com.g01.incident.common.enums.UserRole;
import com.g01.incident.foundation.Models.*;
import com.g01.incident.security.RequireRole;
import com.g01.incident.security.UserContext;
import com.g01.incident.service.assessment.ExternalModel;
import com.g01.incident.service.rule.LocalRuleEngine;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.List;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import static com.g01.incident.common.enums.UserRole.ADMIN;

@RestController
@RequestMapping("/api")
@Validated
public class FoundationController {
    private final AccountService accounts;
    private final CatalogService catalog;
    private final LocalRuleService localRules;
    private final LlmConfigService llmConfig;
    private final ExternalModel externalModel;

    public FoundationController(AccountService accounts, CatalogService catalog,
                                LocalRuleService localRules, LlmConfigService llmConfig,
                                ExternalModel externalModel) {
        this.accounts = accounts;
        this.catalog = catalog;
        this.localRules = localRules;
        this.llmConfig = llmConfig;
        this.externalModel = externalModel;
    }

    @PostMapping("/auth/register")
    public Result<User> register(@Valid @RequestBody Register body) {
        return Result.ok(accounts.register(body));
    }

    @PostMapping("/auth/login")
    public Result<Token> login(@Valid @RequestBody Login body) {
        return Result.ok(accounts.login(body));
    }

    @GetMapping("/auth/profile")
    public Result<User> profile() {
        return Result.ok(accounts.user(UserContext.currentUserId(), false));
    }

    @PutMapping("/auth/password")
    public Result<Void> password(@RequestBody PasswordChange body) {
        accounts.password(body);
        return Result.ok();
    }

    @GetMapping("/users")
    @RequireRole(ADMIN)
    public Result<PageResponse<User>> users(@RequestParam(required=false) String username,
            @RequestParam(required=false) UserRole role, @RequestParam(required=false) @Min(0) @Max(1) Integer status,
            @RequestParam(defaultValue="1") @Positive int page, @RequestParam(defaultValue="20") @Min(1) @Max(100) int size) {
        return Result.ok(accounts.list(Models.normalize(username), role, status, page, size));
    }

    @PutMapping("/users/{id}/role")
    @RequireRole(ADMIN)
    public Result<User> role(@PathVariable @Positive long id, @Valid @RequestBody RoleChange body) {
        return Result.ok(accounts.change(id, body.role(), null));
    }

    @PutMapping("/users/{id}/status")
    @RequireRole(ADMIN)
    public Result<User> status(@PathVariable @Positive long id, @Valid @RequestBody StatusChange body) {
        return Result.ok(accounts.change(id, null, body.status()));
    }

    @GetMapping("/assets")
    public Result<PageResponse<Asset>> assets(@RequestParam(required=false) String keyword,
            @RequestParam(required=false) String category, @RequestParam(required=false) @Min(0) @Max(1) Integer status,
            @RequestParam(defaultValue="1") @Positive int page, @RequestParam(defaultValue="20") @Min(1) @Max(100) int size) {
        return Result.ok(catalog.list(Models.trim(keyword), Models.trim(category), status, page, size));
    }

    @GetMapping("/assets/{id}")
    public Result<Asset> asset(@PathVariable @Positive long id) {
        return Result.ok(catalog.asset(id, false));
    }

    @PostMapping("/assets")
    @RequireRole(ADMIN)
    public Result<Asset> create(@Valid @RequestBody NewAsset body) {
        return Result.ok(catalog.create(body));
    }

    @PutMapping("/assets/{id}")
    @RequireRole(ADMIN)
    public Result<Asset> update(@PathVariable @Positive long id, @Valid @RequestBody AssetChange body) {
        return Result.ok(catalog.update(id, body));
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

    @GetMapping("/local-rules")
    public Result<LocalRuleEngine.Config> localRules() {
        return Result.ok(localRules.get());
    }

    @PutMapping("/local-rules")
    @RequireRole(ADMIN)
    public Result<LocalRuleEngine.Config> updateLocalRules(@Valid @RequestBody LocalRuleChange body) {
        return Result.ok(localRules.update(body));
    }

    @GetMapping("/llm-config")
    public Result<LlmConfigView> llmConfig() {
        return Result.ok(llmConfig.getView());
    }

    @PutMapping("/llm-config")
    @RequireRole(ADMIN)
    public Result<LlmConfigView> updateLlmConfig(@Valid @RequestBody LlmConfigChange body) {
        return Result.ok(llmConfig.update(body));
    }

    @PostMapping("/llm-config/test")
    @RequireRole(ADMIN)
    public Result<ExternalModel.ConnectionTestResult> testLlmConfig(@Valid @RequestBody LlmConfigChange body) {
        return Result.ok(externalModel.testConnection(llmConfig.resolveForTest(body)));
    }
}
