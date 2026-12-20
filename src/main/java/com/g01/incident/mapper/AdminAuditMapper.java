package com.g01.incident.mapper;

import org.apache.ibatis.annotations.Param;

public interface AdminAuditMapper {
    int append(@Param("operatorId") long operatorId, @Param("type") String type, @Param("targetId") long targetId,
               @Param("action") String action, @Param("beforeJson") String beforeJson,
               @Param("afterJson") String afterJson, @Param("requestId") String requestId);
}
