package com.g01.incident.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.g01.incident.model.entity.AiDiscussion;
import com.g01.incident.service.assessment.AiDiscussionService.DiscussionItem;
import java.util.List;
import org.apache.ibatis.annotations.Param;

public interface DiscussionMapper extends BaseMapper<AiDiscussion> {
    record RecentAction(String actionType, String actionDetail, String verifyMethod, String expectedResult) {}

    List<RecentAction> recentActions(@Param("incidentId") long incidentId);
    List<DiscussionItem> history(@Param("incidentId") long incidentId);
}
