package com.g01.incident.controller;

import com.g01.incident.common.Result;
import com.g01.incident.common.enums.UserRole;
import com.g01.incident.model.vo.AssessmentVO;
import com.g01.incident.security.RequireRole;
import com.g01.incident.security.UserContext;
import com.g01.incident.service.assessment.AiDiscussionService;
import com.g01.incident.service.assessment.PreviewAssessmentCache;
import com.g01.incident.service.assessment.ReassessmentService;
import com.g01.incident.service.port.AssessmentPort;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.List;
import org.springframework.http.MediaType;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@Validated
@RequestMapping("/api")
public class AssessmentController {
    private final AssessmentPort assessments;
    private final ReassessmentService reviews;
    private final AiDiscussionService discussions;
    private final PreviewAssessmentCache previewCache;

    public AssessmentController(AssessmentPort assessments, ReassessmentService reviews,
                                AiDiscussionService discussions, PreviewAssessmentCache previewCache) {
        this.assessments = assessments;
        this.reviews = reviews;
        this.discussions = discussions;
        this.previewCache = previewCache;
    }

    public record Preview(@NotNull @Positive Long assetId, @NotBlank @Size(max=120) String title,
                          @NotBlank @Size(max=4000) String description) {
        public Preview {
            title = title == null ? null : title.strip();
            description = description == null ? null : description.strip();
        }
    }

    public record DiscussionRequest(@NotBlank @Size(max=2000) String message, Boolean generateAssessment) {
        public DiscussionRequest {
            message = message == null ? null : message.strip();
        }
    }

    @PostMapping("/ai/preview-assess")
    @RequireRole(UserRole.REPORTER)
    public Result<AssessmentPort.AssessmentOutcome> preview(@Valid @RequestBody Preview request) {
        AssessmentPort.AssessmentOutcome outcome =
                assessments.evaluate(request.assetId(), request.title(), request.description());
        UserContext.LoginUser me = UserContext.get();
        if (me != null) {
            previewCache.put(me.userId(), request.assetId(), request.title(), request.description(), outcome);
        }
        return Result.ok(outcome);
    }

    @PostMapping("/incidents/{id}/ai-assess")
    @RequireRole({UserRole.ANALYST, UserRole.ADMIN})
    public Result<AssessmentVO> reassess(@PathVariable @Positive long id) {
        return Result.ok(reviews.reassess(id));
    }

    @GetMapping("/incidents/{id}/ai-discussions")
    @RequireRole({UserRole.ANALYST, UserRole.ADMIN})
    public Result<List<AiDiscussionService.DiscussionItem>> listDiscussions(@PathVariable @Positive long id) {
        return Result.ok(discussions.list(id));
    }

    @PostMapping("/incidents/{id}/ai-discussions")
    @RequireRole({UserRole.ANALYST, UserRole.ADMIN})
    public Result<AiDiscussionService.DiscussionExchange> discuss(
            @PathVariable @Positive long id, @Valid @RequestBody DiscussionRequest request) {
        boolean gen = request.generateAssessment() == null || request.generateAssessment();
        return Result.ok(discussions.discuss(id, request.message(), gen));
    }

    @PostMapping(value = "/incidents/{id}/ai-discussions/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @RequireRole({UserRole.ANALYST, UserRole.ADMIN})
    public SseEmitter discussStream(
            @PathVariable @Positive long id, @Valid @RequestBody DiscussionRequest request) {
        boolean gen = request.generateAssessment() == null || request.generateAssessment();
        return discussions.discussStream(id, request.message(), gen);
    }
}
