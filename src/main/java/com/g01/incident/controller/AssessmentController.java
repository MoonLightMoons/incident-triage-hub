package com.g01.incident.controller;

import com.g01.incident.common.Result;
import com.g01.incident.common.enums.UserRole;
import com.g01.incident.model.vo.AssessmentVO;
import com.g01.incident.security.RequireRole;
import com.g01.incident.service.assessment.ReassessmentService;
import com.g01.incident.service.port.AssessmentPort;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

@RestController
@Validated
@RequestMapping("/api")
public class AssessmentController {
    private final AssessmentPort assessments;
    private final ReassessmentService reviews;

    public AssessmentController(AssessmentPort assessments, ReassessmentService reviews) {
        this.assessments = assessments;
        this.reviews = reviews;
    }

    public record Preview(@NotNull @Positive Long assetId, @NotBlank @Size(max=120) String title,
                          @NotBlank @Size(max=4000) String description) {
        public Preview {
            title = title == null ? null : title.strip();
            description = description == null ? null : description.strip();
        }
    }

    @PostMapping("/ai/preview-assess")
    @RequireRole(UserRole.REPORTER)
    public Result<AssessmentPort.AssessmentOutcome> preview(@Valid @RequestBody Preview request) {
        return Result.ok(assessments.evaluate(request.assetId(), request.title(), request.description()));
    }

    @PostMapping("/incidents/{id}/ai-assess")
    @RequireRole({UserRole.ANALYST, UserRole.ADMIN})
    public Result<AssessmentVO> reassess(@PathVariable @Positive long id) {
        return Result.ok(reviews.reassess(id));
    }
}
