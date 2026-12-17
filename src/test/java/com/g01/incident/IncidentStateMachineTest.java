package com.g01.incident;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.g01.incident.common.ErrorCode;
import com.g01.incident.common.enums.IncidentStatus;
import com.g01.incident.exception.BusinessException;
import com.g01.incident.service.IncidentStateMachine;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * 状态机全量边校验（成员 B）。
 *
 * <p>《需求规格》§4 的状态图是唯一事实来源。本测试把 8 个状态两两组合（64 条边）
 * 与期望矩阵逐项比对，任何一条边被误加或误删都会失败——这比只抽查几条合法边更有意义。
 */
class IncidentStateMachineTest {

    /** 与需求规格 §4 状态图一一对应的期望邻接表。 */
    private static final Map<IncidentStatus, Set<IncidentStatus>> EXPECTED = new EnumMap<>(IncidentStatus.class);

    static {
        EXPECTED.put(IncidentStatus.PENDING_TRIAGE,
                EnumSet.of(IncidentStatus.TRIAGED, IncidentStatus.REJECTED, IncidentStatus.CANCELLED));
        EXPECTED.put(IncidentStatus.TRIAGED, EnumSet.of(IncidentStatus.IN_PROGRESS));
        EXPECTED.put(IncidentStatus.IN_PROGRESS, EnumSet.of(IncidentStatus.PENDING_VERIFY));
        EXPECTED.put(IncidentStatus.PENDING_VERIFY,
                EnumSet.of(IncidentStatus.RESOLVED, IncidentStatus.IN_PROGRESS));
        EXPECTED.put(IncidentStatus.RESOLVED, EnumSet.of(IncidentStatus.CLOSED));
        EXPECTED.put(IncidentStatus.CLOSED, EnumSet.noneOf(IncidentStatus.class));
        EXPECTED.put(IncidentStatus.REJECTED, EnumSet.noneOf(IncidentStatus.class));
        EXPECTED.put(IncidentStatus.CANCELLED, EnumSet.noneOf(IncidentStatus.class));
    }

    @Test
    @DisplayName("8 个状态两两组合的 64 条边与状态图完全一致")
    void allSixtyFourEdgesMatchStateDiagram() {
        for (IncidentStatus from : IncidentStatus.values()) {
            for (IncidentStatus to : IncidentStatus.values()) {
                boolean expected = EXPECTED.get(from).contains(to);
                assertEquals(expected, IncidentStateMachine.canTransit(from, to),
                        from + " -> " + to + " 的合法性判定错误");
            }
        }
    }

    @ParameterizedTest
    @EnumSource(value = IncidentStatus.class,
            names = {"CLOSED", "REJECTED", "CANCELLED"})
    @DisplayName("三个终态没有任何出边（禁止重开）")
    void terminalStatusesHaveNoOutgoingEdge(IncidentStatus terminal) {
        assertTrue(IncidentStateMachine.isTerminal(terminal));
        assertTrue(IncidentStateMachine.legalTargets(terminal).isEmpty());
        for (IncidentStatus to : IncidentStatus.values()) {
            assertFalse(IncidentStateMachine.canTransit(terminal, to),
                    terminal + " 不应能流转到 " + to);
        }
    }

    @ParameterizedTest
    @EnumSource(value = IncidentStatus.class,
            names = {"PENDING_TRIAGE", "TRIAGED", "IN_PROGRESS", "PENDING_VERIFY", "RESOLVED"})
    @DisplayName("非终态至少有一条出边")
    void nonTerminalStatusesHaveAtLeastOneEdge(IncidentStatus status) {
        assertFalse(IncidentStateMachine.isTerminal(status));
        assertFalse(IncidentStateMachine.legalTargets(status).isEmpty());
    }

    @Test
    @DisplayName("非法流转抛出 40901，并在提示中列出当前允许的目标状态")
    void illegalTransitionThrowsStatusConflict() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> IncidentStateMachine.assertCanTransit(IncidentStatus.PENDING_TRIAGE,
                        IncidentStatus.IN_PROGRESS));
        assertEquals(ErrorCode.STATUS_CONFLICT, ex.getErrorCode());
        assertEquals(40901, ex.getErrorCode().code());
        assertTrue(ex.getMessage().contains("TRIAGED"), "提示应包含当前可用的目标状态");
    }

    @Test
    @DisplayName("合法流转不抛异常")
    void legalTransitionDoesNotThrow() {
        IncidentStateMachine.assertCanTransit(IncidentStatus.PENDING_TRIAGE, IncidentStatus.TRIAGED);
        IncidentStateMachine.assertCanTransit(IncidentStatus.PENDING_VERIFY, IncidentStatus.IN_PROGRESS);
        IncidentStateMachine.assertCanTransit(IncidentStatus.RESOLVED, IncidentStatus.CLOSED);
    }

    @Test
    @DisplayName("待分诊公共池判定：PENDING_TRIAGE 且未被认领")
    void unclaimedPoolRequiresPendingAndNullAssignee() {
        assertTrue(IncidentStateMachine.isUnclaimedPool(IncidentStatus.PENDING_TRIAGE, null));
        assertFalse(IncidentStateMachine.isUnclaimedPool(IncidentStatus.PENDING_TRIAGE, 7L));
        assertFalse(IncidentStateMachine.isUnclaimedPool(IncidentStatus.TRIAGED, null));
    }

    @Test
    @DisplayName("null 入参不视为合法边")
    void nullInputsAreNotLegal() {
        assertFalse(IncidentStateMachine.canTransit(null, IncidentStatus.TRIAGED));
        assertFalse(IncidentStateMachine.canTransit(IncidentStatus.TRIAGED, null));
    }
}
