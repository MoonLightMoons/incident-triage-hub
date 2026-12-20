package com.g01.incident.mapper;

import org.apache.ibatis.annotations.Param;

public interface LocalRuleMapper {
    String config(@Param("id") long id, @Param("lock") boolean lock);
    void upsert(@Param("id") long id, @Param("payload") String payload);
}
