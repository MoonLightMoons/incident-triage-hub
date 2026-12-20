package com.g01.incident.mapper;

import com.g01.incident.foundation.Models.Rule;
import java.util.List;
import org.apache.ibatis.annotations.Param;

public interface SeverityRuleMapper {
    List<Rule> ordered(@Param("lock") boolean lock);
    void change(Rule rule);
}
