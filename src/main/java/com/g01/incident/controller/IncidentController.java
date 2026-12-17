package com.g01.incident.controller;

import com.g01.incident.common.PageResponse;
import com.g01.incident.common.Result;
import com.g01.incident.common.enums.UserRole;
import com.g01.incident.model.dto.IncidentCreateRequest;
import com.g01.incident.model.dto.IncidentListQuery;
import com.g01.incident.model.dto.IncidentUpdateRequest;
import com.g01.incident.model.dto.ActionCreateRequest;
import com.g01.incident.model.dto.ReasonRequest;
import com.g01.incident.model.dto.SubmitVerifyRequest;
import com.g01.incident.model.dto.TriageRequest;
import com.g01.incident.model.dto.VerifyRequest;
import com.g01.incident.model.dto.VersionRequest;
import com.g01.incident.model.vo.ActionVO;
import com.g01.incident.model.vo.IncidentCreateResultVO;
import com.g01.incident.model.vo.IncidentDetailVO;
import com.g01.incident.model.vo.IncidentSummaryVO;
import com.g01.incident.model.vo.TimelineEntryVO;
import com.g01.incident.model.vo.TriageResultVO;
import com.g01.incident.security.RequireRole;
import com.g01.incident.service.ActionService;
import com.g01.incident.service.IncidentCommandService;
import com.g01.incident.service.IncidentQueryService;
import com.g01.incident.service.TimelineService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 工单接口（成员 B 主责，契约 §4 的 #15–#25、#28–#29）。
 *
 * <p>Controller 只做三件事：接收并校验入参、声明 {@code @RequireRole} 角色准入、包装 {@link Result}。
 * 数据归属校验、状态机、事务与并发控制全部在 Service 层，Controller 不得直接调用 Mapper。
 *
 * <p>角色准入（{@code 40301}）与归属校验（{@code 40302}）的分工见 {@code IncidentAccessGuard}。
 */
@Validated
@RestController
@RequestMapping("/api/incidents")
public class IncidentController {

    private final IncidentCommandService commandService;
    private final IncidentQueryService queryService;
    private final ActionService actionService;
    private final TimelineService timelineService;

    public IncidentController(IncidentCommandService commandService,
                              IncidentQueryService queryService,
                              ActionService actionService,
                              TimelineService timelineService) {
        this.commandService = commandService;
        this.queryService = queryService;
        this.actionService = actionService;
        this.timelineService = timelineService;
    }

    /** #15 正式上报。 */
    @PostMapping
    @RequireRole(UserRole.REPORTER)
    public Result<IncidentCreateResultVO> create(@Valid @RequestBody IncidentCreateRequest request) {
        return Result.ok(commandService.create(request));
    }

    /** #16 事件列表：可见范围由 SQL 层先行注入，再叠加过滤与分页。 */
    @GetMapping
    public Result<PageResponse<IncidentSummaryVO>> list(@ModelAttribute IncidentListQuery query) {
        return Result.ok(queryService.list(query));
    }

    /** #17 工单详情：主表 + 资产 + 协作者一次 JOIN 取回，评估历史独立分页。 */
    @GetMapping("/{id}")
    public Result<IncidentDetailVO> detail(@PathVariable @Positive long id,
                                           @RequestParam(required = false) Long assessmentPage,
                                           @RequestParam(required = false) Long assessmentSize) {
        return Result.ok(queryService.detail(id, assessmentPage, assessmentSize));
    }

    /** #18 补充描述（仅原上报人、待分诊）。 */
    @PutMapping("/{id}")
    @RequireRole(UserRole.REPORTER)
    public Result<IncidentSummaryVO> updateDescription(@PathVariable @Positive long id,
                                                       @Valid @RequestBody IncidentUpdateRequest request) {
        return Result.ok(commandService.updateDescription(id, request));
    }

    /** #19 认领并定级。 */
    @PostMapping("/{id}/triage")
    @RequireRole(UserRole.ANALYST)
    public Result<TriageResultVO> triage(@PathVariable @Positive long id,
                                         @Valid @RequestBody TriageRequest request) {
        return Result.ok(commandService.triage(id, request));
    }

    /** #20 开始处置。 */
    @PostMapping("/{id}/start")
    @RequireRole(UserRole.ANALYST)
    public Result<IncidentSummaryVO> start(@PathVariable @Positive long id,
                                           @Valid @RequestBody VersionRequest request) {
        return Result.ok(commandService.start(id, request));
    }

    /** #21 提请验证（同事务写入 REPAIR 处置记录）。 */
    @PostMapping("/{id}/submit-verify")
    @RequireRole(UserRole.ANALYST)
    public Result<IncidentSummaryVO> submitVerify(@PathVariable @Positive long id,
                                                  @Valid @RequestBody SubmitVerifyRequest request) {
        return Result.ok(commandService.submitVerify(id, request));
    }

    /** #22 复测确认（通过进入 RESOLVED，未通过退回 IN_PROGRESS）。 */
    @PostMapping("/{id}/verify")
    @RequireRole(UserRole.REPORTER)
    public Result<IncidentSummaryVO> verify(@PathVariable @Positive long id,
                                            @Valid @RequestBody VerifyRequest request) {
        return Result.ok(commandService.verify(id, request));
    }

    /** #23 驳回。 */
    @PostMapping("/{id}/reject")
    @RequireRole(UserRole.ANALYST)
    public Result<IncidentSummaryVO> reject(@PathVariable @Positive long id,
                                            @Valid @RequestBody ReasonRequest request) {
        return Result.ok(commandService.reject(id, request));
    }

    /** #24 撤回。 */
    @PostMapping("/{id}/cancel")
    @RequireRole(UserRole.REPORTER)
    public Result<IncidentSummaryVO> cancel(@PathVariable @Positive long id,
                                            @Valid @RequestBody ReasonRequest request) {
        return Result.ok(commandService.cancel(id, request));
    }

    /** #25 归档。 */
    @PostMapping("/{id}/close")
    @RequireRole(UserRole.ADMIN)
    public Result<IncidentSummaryVO> close(@PathVariable @Positive long id,
                                           @Valid @RequestBody VersionRequest request) {
        return Result.ok(commandService.close(id, request));
    }

    /** #28 追加应急处置记录（仅当前处理人、仅处置中；不改变状态与版本号）。 */
    @PostMapping("/{id}/actions")
    @RequireRole(UserRole.ANALYST)
    public Result<ActionVO> appendAction(@PathVariable @Positive long id,
                                         @Valid @RequestBody ActionCreateRequest request) {
        return Result.ok(actionService.append(id, request));
    }

    /** #29 时间轴：状态变更与处置记录在数据库侧合并后统一分页。 */
    @GetMapping("/{id}/timeline")
    public Result<PageResponse<TimelineEntryVO>> timeline(@PathVariable @Positive long id,
                                                          @RequestParam(required = false) Long page,
                                                          @RequestParam(required = false) Long size) {
        return Result.ok(timelineService.timeline(id, page, size));
    }
}
