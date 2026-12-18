package com.g01.incident.mapper;

import com.g01.incident.model.row.ActionInsertRow;
import com.g01.incident.model.row.AssessmentInsertRow;
import com.g01.incident.model.row.AssetRow;
import com.g01.incident.model.vo.ActionVO;
import com.g01.incident.model.vo.AssessmentVO;
import java.util.List;
import org.apache.ibatis.annotations.Param;

/** 读取资产与分级规则，维护工单评估和处置记录。写操作使用调用方事务。 */
public interface CollaborationMapper {

    AssetRow selectAssetById(@Param("id") long id);

    /** 事务内共享锁重查资产：防止“上报途中资产被停用”的竞态。 */
    AssetRow selectAssetForShare(@Param("id") long id);

    /** 按影响分命中当前分级字典的等级编码；区间异常时返回 null。 */
    String selectSeverityCodeByScore(@Param("score") int score);

    int insertAssessment(AssessmentInsertRow row);

    AssessmentVO selectAssessmentById(@Param("assessmentId") long assessmentId);

    AssessmentVO selectFirstAssessment(@Param("incidentId") long incidentId);

    List<AssessmentVO> selectAssessments(@Param("incidentId") long incidentId,
                                         @Param("offset") long offset,
                                         @Param("size") long size);

    long countAssessments(@Param("incidentId") long incidentId);

    int markAssessmentAdopted(@Param("assessmentId") long assessmentId);

    int insertAction(ActionInsertRow row);

    /** 按主键读取处置记录，用于 #28 追加成功后回显。 */
    ActionVO selectActionById(@Param("actionId") long actionId);
}
