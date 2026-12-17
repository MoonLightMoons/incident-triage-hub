package com.g01.incident.service;

import com.g01.incident.common.ErrorCode;
import com.g01.incident.common.enums.IncidentStatus;
import com.g01.incident.exception.BusinessException;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 工单状态机（成员 B 主责）：集中维护《需求规格》§4 定义的全部合法有向边。
 *
 * <pre>
 * PENDING_TRIAGE ──认领定级──► TRIAGED ──开始处置──► IN_PROGRESS ──提请验证──► PENDING_VERIFY
 *        │                                              ▲                              │
 *        ├──驳回──► REJECTED（终态）                     └──────验证未通过──────────────┤
 *        └──撤回──► CANCELLED（终态）                                                  │
 *                                                        RESOLVED ◄──验证通过──────────┘
 *                                                            │
 *                                                        归档└──► CLOSED（终态）
 * </pre>
 *
 * <p>设计要点：
 * <ul>
 *   <li>状态图是唯一事实来源。任何未在此登记的跳转一律 {@code 40901}，服务层不得自行拼装条件。</li>
 *   <li>本类只做“边”的判定，不校验角色与归属（由 {@code IncidentAccessGuard} 负责），
 *       也不校验前置业务条件（如“待分诊且未被认领”由条件更新 SQL 的 WHERE 兜底）。</li>
 *   <li>无状态、线程安全，可被任意多请求并发调用。</li>
 * </ul>
 */
public final class IncidentStateMachine {

    private static final Map<IncidentStatus, Set<IncidentStatus>> ALLOWED = new EnumMap<>(IncidentStatus.class);

    static {
        ALLOWED.put(IncidentStatus.PENDING_TRIAGE,
                EnumSet.of(IncidentStatus.TRIAGED, IncidentStatus.REJECTED, IncidentStatus.CANCELLED));
        ALLOWED.put(IncidentStatus.TRIAGED, EnumSet.of(IncidentStatus.IN_PROGRESS));
        ALLOWED.put(IncidentStatus.IN_PROGRESS, EnumSet.of(IncidentStatus.PENDING_VERIFY));
        ALLOWED.put(IncidentStatus.PENDING_VERIFY,
                EnumSet.of(IncidentStatus.RESOLVED, IncidentStatus.IN_PROGRESS));
        ALLOWED.put(IncidentStatus.RESOLVED, EnumSet.of(IncidentStatus.CLOSED));
        // 三个终态均无出边：禁止重开、禁止物理删除；复发故障须新建工单并引用原工单号
        ALLOWED.put(IncidentStatus.CLOSED, EnumSet.noneOf(IncidentStatus.class));
        ALLOWED.put(IncidentStatus.REJECTED, EnumSet.noneOf(IncidentStatus.class));
        ALLOWED.put(IncidentStatus.CANCELLED, EnumSet.noneOf(IncidentStatus.class));
    }

    private IncidentStateMachine() {
    }

    /** 合法目标状态集合（只读，供错误提示与前端引导使用）。 */
    public static Set<IncidentStatus> legalTargets(IncidentStatus from) {
        Set<IncidentStatus> targets = ALLOWED.get(from);
        return targets == null ? Set.of() : Collections.unmodifiableSet(targets);
    }

    public static boolean canTransit(IncidentStatus from, IncidentStatus to) {
        if (from == null || to == null) {
            return false;
        }
        return ALLOWED.getOrDefault(from, Set.of()).contains(to);
    }

    /**
     * 校验一条状态边是否合法，不合法立即抛 {@code 40901}。
     *
     * @throws BusinessException 业务码 {@code 40901}（当前状态不支持该操作）
     */
    public static void assertCanTransit(IncidentStatus from, IncidentStatus to) {
        if (!canTransit(from, to)) {
            throw BusinessException.of(ErrorCode.STATUS_CONFLICT,
                    "工单当前状态为 " + from + "，不支持流转至 " + to
                            + "；当前允许的目标状态：" + describe(legalTargets(from)));
        }
    }

    /** 终态判定：{@code CLOSED} / {@code REJECTED} / {@code CANCELLED}。 */
    public static boolean isTerminal(IncidentStatus status) {
        return status != null && status.isTerminal();
    }

    /** 是否为“待分诊且未认领”的公共池状态。 */
    public static boolean isUnclaimedPool(IncidentStatus status, Long assigneeId) {
        return status == IncidentStatus.PENDING_TRIAGE && assigneeId == null;
    }

    private static String describe(Set<IncidentStatus> targets) {
        if (targets.isEmpty()) {
            return "无（终态）";
        }
        return targets.stream().map(Enum::name).collect(Collectors.joining(" / "));
    }
}
