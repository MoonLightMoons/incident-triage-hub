package com.g01.incident.controller;

import com.g01.incident.common.Result;
import com.g01.incident.dto.LlmConfigChange;
import com.g01.incident.security.RequireRole;
import com.g01.incident.service.LlmConfigService;
import com.g01.incident.service.assessment.ExternalModel;
import com.g01.incident.vo.LlmConfigView;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

import static com.g01.incident.common.enums.UserRole.ADMIN;

/** 外部 LLM 动态配置接口（契约 #35、#36、#39）：脱敏查询、更新热生效、连通性测试。 */
@RestController
@RequestMapping("/api")
public class LlmConfigController {
    private final LlmConfigService llmConfig;
    private final ExternalModel externalModel;

    public LlmConfigController(LlmConfigService llmConfig, ExternalModel externalModel) {
        this.llmConfig = llmConfig;
        this.externalModel = externalModel;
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
