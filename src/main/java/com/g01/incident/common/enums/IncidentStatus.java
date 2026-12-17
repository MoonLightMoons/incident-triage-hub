package com.g01.incident.common.enums;

/**
 * 工单状态。6 个主线状态 + 2 个异常终态；合法有向边由 IncidentStateMachine 集中维护（B 负责）。
 */
public enum IncidentStatus {
    PENDING_TRIAGE,
    TRIAGED,
    IN_PROGRESS,
    PENDING_VERIFY,
    RESOLVED,
    CLOSED,
    REJECTED,
    CANCELLED;

    public boolean isTerminal() {
        return this == CLOSED || this == REJECTED || this == CANCELLED;
    }
}
