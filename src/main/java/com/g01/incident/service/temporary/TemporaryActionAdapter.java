package com.g01.incident.service.temporary;

import com.g01.incident.mapper.CollaborationMapper;
import com.g01.incident.model.row.ActionInsertRow;
import com.g01.incident.service.port.ActionPort;
import java.time.LocalDateTime;

/**
 * 处置记录端口的<b>临时</b>实现，等成员 C 交付正式服务后自动让位。
 *
 * <p>只实现 B 主线需要的 {@code REPAIR} 写入；日常追加记录与时间轴由 C 的主责接口完成。
 */
class TemporaryActionAdapter implements ActionPort {

    private final CollaborationMapper collaborationMapper;

    TemporaryActionAdapter(CollaborationMapper collaborationMapper) {
        this.collaborationMapper = collaborationMapper;
    }

    @Override
    public long recordRepair(long incidentId, long operatorId, String repairSummary,
                             String verifyMethod, String expectedResult, Integer costMinutes,
                             LocalDateTime now) {
        ActionInsertRow row = new ActionInsertRow();
        row.setIncidentId(incidentId);
        row.setOperatorId(operatorId);
        row.setActionType("REPAIR");
        row.setActionDetail(repairSummary);
        row.setCostMinutes(costMinutes);
        row.setVerifyMethod(verifyMethod);
        row.setExpectedResult(expectedResult);
        row.setCreatedAt(now);
        collaborationMapper.insertAction(row);
        return row.getId();
    }
}
